package com.damlink.stock.service;

import com.damlink.stock.config.StockProperties;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.dto.MovementResponse;
import com.damlink.stock.dto.StockLevelResponse;
import com.damlink.stock.dto.UnitResponse;
import com.damlink.stock.dto.UnitStatusUpdateRequest;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.ErrorCodes;
import com.damlink.stock.exception.ForbiddenOperationException;
import com.damlink.stock.exception.ResourceNotFoundException;
import com.damlink.stock.mapper.UnitMapper;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.OrderLineRepository;
import com.damlink.stock.repository.StockCount;
import com.damlink.stock.repository.StockMovementRepository;
import com.damlink.stock.repository.StorageCenterRepository;
import com.damlink.stock.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/** Règles métier des unités : lecture, quarantaine / levée / destruction, entrée, péremption. */
@Service
public class UnitService {

    private static final Logger log = LoggerFactory.getLogger(UnitService.class);

    private final BloodUnitRepository unitRepository;
    private final StorageCenterRepository centerRepository;
    private final OrderLineRepository orderLineRepository;
    private final StockMovementRepository movementRepository;
    private final MovementRecorder movementRecorder;
    private final StockLevelMonitor stockLevelMonitor;
    private final StockProperties properties;
    private final StockClock stockClock;
    private final CurrentUser currentUser;

    public UnitService(BloodUnitRepository unitRepository, StorageCenterRepository centerRepository,
                       OrderLineRepository orderLineRepository, StockMovementRepository movementRepository,
                       MovementRecorder movementRecorder, StockLevelMonitor stockLevelMonitor,
                       StockProperties properties, StockClock stockClock, CurrentUser currentUser) {
        this.unitRepository = unitRepository;
        this.centerRepository = centerRepository;
        this.orderLineRepository = orderLineRepository;
        this.movementRepository = movementRepository;
        this.movementRecorder = movementRecorder;
        this.stockLevelMonitor = stockLevelMonitor;
        this.properties = properties;
        this.stockClock = stockClock;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public Page<UnitResponse> search(BloodGroup bloodGroup, UnitStatus status, ProductType productType, Long centerId,
                                     Pageable pageable) {
        SortPolicy.check(pageable.getSort(), SortPolicy.UNIT_PROPERTIES);
        LocalDate today = stockClock.today();
        return unitRepository.search(bloodGroup, status, productType, centerId, pageable)
                .map(unit -> UnitMapper.toResponse(unit, today));
    }

    /**
     * GET /units/{code} : STOCK_MANAGER voit tout ; HOSPITAL (appel MS5 avec jeton relayé) ne voit
     * qu'une unité qui lui a été délivrée (contrat §4).
     */
    @Transactional(readOnly = true)
    public UnitResponse getByCode(String code) {
        BloodUnit unit = findUnit(code);
        if (!currentUser.hasRole("STOCK_MANAGER")) {
            Long hospitalId = currentUser.requireHospitalId();
            if (!hospitalId.equals(unit.getDeliveredToHospitalId())) {
                throw new ForbiddenOperationException("L'unité " + code + " n'a pas été délivrée à votre hôpital");
            }
        }
        return UnitMapper.toResponse(unit, stockClock.today());
    }

    @Transactional(readOnly = true)
    public List<MovementResponse> movements(String code) {
        findUnit(code);
        return movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc(code).stream()
                .map(UnitMapper::toResponse)
                .toList();
    }

    /**
     * Niveaux de stock : 8 lignes par centre (ordre de l'enum BloodGroup). Avec centerId : ce centre
     * (404 s'il n'existe pas) ; sans : tous les centres actifs.
     */
    @Transactional(readOnly = true)
    public List<StockLevelResponse> summary(Long centerId) {
        List<StorageCenter> centers = centerId != null
                ? List.of(centerRepository.findById(centerId)
                        .orElseThrow(() -> new ResourceNotFoundException("Centre " + centerId + " introuvable")))
                : centerRepository.findByActiveTrueOrderByIdAsc();
        Map<String, Long> counts = unitRepository.countAvailableByCenterAndGroup(stockClock.today()).stream()
                .collect(Collectors.toMap(c -> key(c.centerId(), c.bloodGroup()), StockCount::available));
        List<StockLevelResponse> levels = new ArrayList<>();
        for (StorageCenter center : centers) {
            for (BloodGroup group : BloodGroup.values()) {
                int available = counts.getOrDefault(key(center.getId(), group), 0L).intValue();
                int threshold = properties.thresholdFor(group);
                levels.add(new StockLevelResponse(center.getId(), center.getCode(), group, available, threshold,
                        available < threshold));
            }
        }
        return levels;
    }

    /**
     * PATCH /units/{code}/status (contrat §1.2) : QUARANTINED, AVAILABLE (= levée de quarantaine,
     * seulement depuis QUARANTINED ; statut réel AVAILABLE ou RESERVED calculé ici) ou DESTROYED.
     */
    @Transactional
    public UnitResponse changeStatus(String code, UnitStatusUpdateRequest request) {
        BloodUnit unit = findUnit(code);
        UnitStatus target = request.status();
        if (!UnitStatusPolicy.MANUAL_TARGETS.contains(target)) {
            throw UnitStatusPolicy.invalid(unit.getStatus(), target);
        }
        UnitStatus effective = target;
        if (target == UnitStatus.AVAILABLE) {
            if (unit.getStatus() != UnitStatus.QUARANTINED) {
                throw UnitStatusPolicy.invalid(unit.getStatus(), target);
            }
            if (stockClock.isExpired(unit.getExpiryDate())) {
                throw new BusinessRuleException(ErrorCodes.UNIT_EXPIRED,
                        "L'unité " + code + " est périmée depuis le " + unit.getExpiryDate()
                                + " : levée de quarantaine impossible, la détruire");
            }
            if (orderLineRepository.existsByUnitIdAndOrderStatus(unit.getId(), OrderStatus.RESERVED)) {
                effective = UnitStatus.RESERVED;
            }
        }
        UnitStatus from = unit.getStatus();
        movementRecorder.transition(unit, effective, null, request.reason());
        unitRepository.saveAndFlush(unit);
        stockLevelMonitor.check(unit.getCenter(), unit.getBloodGroup());
        log.info("Unite {} : {} -> {}", code, from, effective);
        return UnitMapper.toResponse(unit, stockClock.today());
    }

    /**
     * Entrée d'une poche qualifiée (consommateur de bag.qualified). Code déjà connu : ignoré
     * (WARN), renvoie vide. Centre inconnu : exception (le message partira en DLQ) ; centre inactif :
     * 409 CENTER_INACTIVE. Valeurs par défaut : RED_CELLS, péremption = date locale de collectedAt +
     * shelf-life-days, centre par défaut. Mouvement ENTRY avec l'acteur fourni, puis niveau réévalué.
     */
    @Transactional
    public Optional<UnitResponse> addQualifiedUnit(QualifiedUnitCommand command, String actor) {
        Objects.requireNonNull(command.bagCode(), "bagCode");
        if (unitRepository.existsByCode(command.bagCode())) {
            log.warn("Unite {} deja connue : entree ignoree", command.bagCode());
            return Optional.empty();
        }
        Long centerId = command.storageCenterId() != null ? command.storageCenterId() : properties.getDefaultCenterId();
        StorageCenter center = centerRepository.findById(centerId)
                .orElseThrow(() -> new ResourceNotFoundException("Centre " + centerId + " introuvable"));
        if (!center.isActive()) {
            throw new BusinessRuleException(ErrorCodes.CENTER_INACTIVE, "Le centre " + center.getCode() + " est inactif");
        }
        ProductType productType = command.productType() != null ? command.productType() : ProductType.RED_CELLS;
        LocalDate expiryDate = command.expiryDate() != null
                ? command.expiryDate()
                : StockClock.localDate(command.collectedAt()).plusDays(properties.shelfLifeDaysFor(productType));

        BloodUnit unit = new BloodUnit();
        unit.setCode(command.bagCode());
        unit.setDonationId(command.donationId());
        unit.setBloodGroup(command.bloodGroup());
        unit.setProductType(productType);
        unit.setCollectedAt(command.collectedAt());
        unit.setQualifiedAt(command.qualifiedAt());
        unit.setExpiryDate(expiryDate);
        unit.setStatus(UnitStatus.AVAILABLE);
        unit.setCenter(center);
        unit.setCreatedAt(stockClock.now());
        unit.setUpdatedAt(stockClock.now());
        unitRepository.save(unit);
        movementRecorder.recordEntry(unit, actor);
        stockLevelMonitor.check(center, unit.getBloodGroup());
        log.info("Unite {} entree en stock ({} {}, centre {}, peremption {})", unit.getCode(), unit.getBloodGroup(),
                productType, center.getCode(), expiryDate);
        return Optional.of(UnitMapper.toResponse(unit, stockClock.today()));
    }

    /**
     * Transfusion enregistrée par MS5 (consommateur de transfusion.recorded, contrat §7) :
     * DELIVERED -> TRANSFUSED, mouvement TRANSFUSION avec l'acteur fourni. Déjà TRANSFUSED : sans
     * effet, renvoie false. Unité inconnue : ResourceNotFoundException ; autre statut : 409
     * INVALID_STATUS_TRANSITION ; hospitalId différent de deliveredToHospitalId : HOSPITAL_MISMATCH.
     * Une unité DELIVERED n'est pas dans le niveau de stock : pas de réévaluation du seuil.
     */
    @Transactional
    public boolean recordTransfusion(String unitCode, Long hospitalId, Long transfusionId, String actor) {
        BloodUnit unit = findUnit(unitCode);
        if (unit.getStatus() == UnitStatus.TRANSFUSED) {
            log.info("Unite {} deja transfusee : transfusion {} sans effet", unitCode, transfusionId);
            return false;
        }
        if (unit.getStatus() != UnitStatus.DELIVERED) {
            throw new BusinessRuleException(ErrorCodes.INVALID_STATUS_TRANSITION,
                    "L'unité " + unitCode + " est " + unit.getStatus() + " : seule une unité DELIVERED peut être transfusée");
        }
        if (!hospitalId.equals(unit.getDeliveredToHospitalId())) {
            throw new BusinessRuleException(ErrorCodes.HOSPITAL_MISMATCH,
                    "L'unité " + unitCode + " a été délivrée à l'hôpital " + unit.getDeliveredToHospitalId()
                            + ", pas à l'hôpital " + hospitalId);
        }
        movementRecorder.transition(unit, UnitStatus.TRANSFUSED, null, "Transfusion " + transfusionId, actor);
        unitRepository.saveAndFlush(unit);
        log.info("Unite {} transfusee (transfusion {}, hopital {})", unitCode, transfusionId, hospitalId);
        return true;
    }

    /**
     * Tâche de péremption : unités AVAILABLE et RESERVED périmées (expiryDate &lt; today) -> EXPIRED,
     * mouvement EXPIRY (acteur system), ligne de commande gardée ; niveaux réévalués. Les unités en
     * quarantaine ne sont pas touchées (contrat §1.2).
     */
    @Transactional
    public int expireOutdatedUnits(LocalDate today) {
        List<BloodUnit> outdated = unitRepository.findOutdated(EnumSet.of(UnitStatus.AVAILABLE, UnitStatus.RESERVED), today);
        Map<String, BloodUnit> pairs = new LinkedHashMap<>();
        for (BloodUnit unit : outdated) {
            boolean wasAvailable = unit.getStatus() == UnitStatus.AVAILABLE;
            movementRecorder.transition(unit, UnitStatus.EXPIRED, null, "Périmée le " + unit.getExpiryDate(),
                    CurrentUser.SYSTEM);
            if (wasAvailable) {
                pairs.putIfAbsent(key(unit.getCenter().getId(), unit.getBloodGroup()), unit);
            }
        }
        unitRepository.saveAllAndFlush(outdated);
        pairs.values().forEach(u -> stockLevelMonitor.check(u.getCenter(), u.getBloodGroup()));
        return outdated.size();
    }

    private BloodUnit findUnit(String code) {
        return unitRepository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("Unité " + code + " introuvable"));
    }

    private static String key(Long centerId, BloodGroup group) {
        return centerId + ":" + group;
    }
}
