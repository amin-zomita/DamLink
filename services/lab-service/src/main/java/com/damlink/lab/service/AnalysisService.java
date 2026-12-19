package com.damlink.lab.service;

import com.damlink.lab.config.LabProperties;
import com.damlink.lab.domain.ProductType;
import com.damlink.lab.domain.RejectionCategory;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import com.damlink.lab.domain.Analysis;
import com.damlink.lab.domain.AnalysisStatus;
import com.damlink.lab.domain.TestResult;
import com.damlink.lab.dto.AnalysisResponse;
import com.damlink.lab.dto.CreateAnalysisRequest;
import com.damlink.lab.dto.Decision;
import com.damlink.lab.dto.DecisionRequest;
import com.damlink.lab.dto.ResultsRequest;
import com.damlink.lab.exception.BusinessRuleException;
import com.damlink.lab.exception.InvalidSortException;
import com.damlink.lab.exception.ResourceNotFoundException;
import com.damlink.lab.mapper.AnalysisMapper;
import com.damlink.lab.messaging.EventPublisher;
import com.damlink.lab.messaging.event.BagQualifiedPayload;
import com.damlink.lab.messaging.event.BagRejectedPayload;
import com.damlink.lab.messaging.event.DonationCollectedPayload;
import com.damlink.lab.messaging.event.EventEnvelope;
import com.damlink.lab.messaging.event.EventTypes;
import com.damlink.lab.messaging.event.TransfusionReactionPayload;
import com.damlink.lab.repository.AnalysisRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
public class AnalysisService {

    private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);

    private static final ZoneId ZONE = ZoneId.of("Africa/Tunis");

    /** Propriétés triables : les champs scalaires d'AnalysisResponse, de même nom dans l'entité. */
    private static final Set<String> SORTABLE_PROPERTIES = Set.of("id", "bagCode", "donationId", "donorId",
            "declaredBloodGroup", "confirmedBloodGroup", "status", "rejectionReason", "rejectionCategory",
            "collectedAt", "reviewRequested", "reviewReason", "createdAt", "decidedAt");

    private final AnalysisRepository repository;
    private final EventPublisher events;
    private final LabProperties properties;

    public AnalysisService(AnalysisRepository repository, EventPublisher events, LabProperties properties) {
        this.repository = repository;
        this.events = events;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public Page<AnalysisResponse> list(AnalysisStatus status, Pageable pageable) {
        ensureSortable(pageable.getSort());
        Page<Analysis> page = status == null ? repository.findAll(pageable) : repository.findByStatus(status, pageable);
        return page.map(AnalysisMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public AnalysisResponse get(Long id) {
        return AnalysisMapper.toResponse(find(id));
    }

    @Transactional
    public AnalysisResponse create(CreateAnalysisRequest request) {
        if (repository.existsByBagCode(request.bagCode())) {
            throw new BusinessRuleException("BAG_ALREADY_ANALYSED",
                    "Une analyse existe déjà pour la poche " + request.bagCode());
        }
        Analysis analysis = new Analysis(request.bagCode(), request.donationId(), request.donorId(), request.bloodGroup(),
                request.collectedAt());
        Analysis saved = repository.save(analysis);
        log.info("Analyse créée pour la poche {}", saved.getBagCode());
        return AnalysisMapper.toResponse(saved);
    }

    /** Appelé par le consommateur de donation.collected : idempotent aussi par code de poche. */
    @Transactional
    public void createFromEvent(DonationCollectedPayload payload) {
        if (repository.existsByBagCode(payload.bagCode())) {
            log.warn("Analyse déjà existante pour la poche {}, événement du don {} ignoré", payload.bagCode(),
                    payload.donationId());
            return;
        }
        Analysis analysis = new Analysis(payload.bagCode(), payload.donationId(), payload.donorId(), payload.bloodGroup(),
                payload.collectedAt());
        repository.save(analysis);
        log.info("Analyse créée depuis donation.collected pour la poche {}", payload.bagCode());
    }

    /** Appelé par le consommateur de transfusion.reaction.reported : marque l'analyse à réexaminer. */
    @Transactional
    public void requestReview(TransfusionReactionPayload payload) {
        repository.findByBagCode(payload.unitCode()).ifPresentOrElse(analysis -> {
            String reason = "Réaction transfusionnelle signalée"
                    + (payload.severity() == null ? "" : " (gravité " + payload.severity() + ")");
            analysis.requestReview(reason);
            repository.save(analysis);
            log.info("Analyse de la poche {} marquée à réexaminer", payload.unitCode());
        }, () -> log.warn("Réaction signalée pour la poche {} : aucune analyse connue, événement ignoré",
                payload.unitCode()));
    }

    /** Saisie ou correction des résultats, tant que l'analyse n'est pas décidée. */
    @Transactional
    public AnalysisResponse recordResults(Long id, ResultsRequest request) {
        Analysis analysis = find(id);
        ensureNotDecided(analysis);
        TestResult results = new TestResult(request.hiv(), request.hbv(), request.hcv(),
                request.syphilis(), request.hemoglobin());
        analysis.recordResults(results, request.confirmedBloodGroup());
        return AnalysisMapper.toResponse(repository.save(analysis));
    }

    @Transactional
    public AnalysisResponse decide(Long id, DecisionRequest request) {
        Analysis analysis = find(id);
        ensureNotDecided(analysis);
        if (analysis.getTestResult() == null || analysis.getConfirmedBloodGroup() == null) {
            throw new BusinessRuleException("RESULTS_MISSING",
                    "Impossible de décider : les résultats de l'analyse ne sont pas saisis");
        }
        if (request.decision() == Decision.QUALIFIED) {
            if (analysis.getTestResult().hasPositiveTest()) {
                throw new BusinessRuleException("POSITIVE_RESULT",
                        "Impossible de qualifier une poche dont un test est positif");
            }
            // Analyse antérieure au lot B5 : sans date de prélèvement, MS4 refuserait bag.qualified.
            if (analysis.getCollectedAt() == null) {
                throw new BusinessRuleException("COLLECTED_AT_MISSING",
                        "Impossible de qualifier : la date de prélèvement de la poche est inconnue");
            }
            analysis.qualify();
        } else {
            analysis.reject(request.reason().trim(), rejectionCategory(analysis, request));
        }
        Analysis saved = repository.save(analysis);
        publishDecision(saved);
        log.info("Poche {} : décision {}", saved.getBagCode(), saved.getStatus());
        return AnalysisMapper.toResponse(saved);
    }

    /** Catégorie absente : MEDICAL, par prudence. Un test positif ne peut pas être classé TECHNICAL. */
    private static RejectionCategory rejectionCategory(Analysis analysis, DecisionRequest request) {
        if (request.reasonCategory() != RejectionCategory.TECHNICAL) {
            return RejectionCategory.MEDICAL;
        }
        if (analysis.getTestResult().hasPositiveTest()) {
            throw new BusinessRuleException("MEDICAL_REASON_REQUIRED",
                    "Un test est positif : le rejet doit avoir la catégorie MEDICAL");
        }
        return RejectionCategory.TECHNICAL;
    }

    /** Publié dans la transaction, envoyé à RabbitMQ seulement après le commit. */
    private void publishDecision(Analysis a) {
        if (a.getStatus() == AnalysisStatus.QUALIFIED) {
            events.publish(EventEnvelope.of(EventTypes.BAG_QUALIFIED,
                    new BagQualifiedPayload(a.getBagCode(), a.getDonationId(), a.getConfirmedBloodGroup(),
                            ProductType.RED_CELLS, a.getCollectedAt(), a.getDecidedAt(),
                            expiryDate(a.getCollectedAt()), null)));
        } else {
            events.publish(EventEnvelope.of(EventTypes.BAG_REJECTED,
                    new BagRejectedPayload(a.getId(), a.getBagCode(), a.getDonationId(), a.getDonorId(),
                            a.getRejectionReason(), a.getRejectionCategory(), a.getDecidedAt())));
        }
    }

    /** Même calcul que MS4 : date du prélèvement (Africa/Tunis) + durée de conservation. */
    private LocalDate expiryDate(Instant collectedAt) {
        return LocalDate.ofInstant(collectedAt, ZONE).plusDays(properties.redCellsShelfLifeDays());
    }

    private static void ensureSortable(Sort sort) {
        for (Sort.Order order : sort) {
            if (!SORTABLE_PROPERTIES.contains(order.getProperty())) {
                throw new InvalidSortException(order.getProperty());
            }
        }
    }

    private Analysis find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Analyse " + id + " introuvable"));
    }

    private void ensureNotDecided(Analysis analysis) {
        if (analysis.isDecided()) {
            throw new BusinessRuleException("ANALYSIS_ALREADY_DECIDED",
                    "L'analyse de la poche " + analysis.getBagCode() + " est déjà décidée (" + analysis.getStatus() + ")");
        }
    }
}
