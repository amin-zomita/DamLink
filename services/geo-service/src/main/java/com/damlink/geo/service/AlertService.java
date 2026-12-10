package com.damlink.geo.service;

import com.damlink.geo.config.GeoProperties;
import com.damlink.geo.domain.AlertRecipient;
import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.domain.BloodCompatibility;
import com.damlink.geo.domain.EmergencyAlert;
import com.damlink.geo.dto.AlertDetailResponse;
import com.damlink.geo.dto.AlertResponse;
import com.damlink.geo.dto.AlertStatusUpdateRequest;
import com.damlink.geo.dto.MyAlertResponse;
import com.damlink.geo.dto.NearbyDonorResponse;
import com.damlink.geo.exception.BusinessRuleException;
import com.damlink.geo.exception.ResourceNotFoundException;
import com.damlink.geo.mapper.AlertMapper;
import com.damlink.geo.messaging.event.StockLevelCriticalPayload;
import com.damlink.geo.repository.AlertRecipientRepository;
import com.damlink.geo.repository.EmergencyAlertRepository;
import com.damlink.geo.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Alertes d'urgence : création sur stock.level.critical (contrat §7.1), consultation, clôture. */
@Service
public class AlertService {

    public static final String INVALID_STATUS_TRANSITION = "INVALID_STATUS_TRANSITION";

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final EmergencyAlertRepository alerts;
    private final AlertRecipientRepository recipients;
    private final NearbyDonorService nearbyDonorService;
    private final GeoProperties properties;
    private final Clock clock;
    private final CurrentUser currentUser;

    public AlertService(EmergencyAlertRepository alerts, AlertRecipientRepository recipients,
                        NearbyDonorService nearbyDonorService, GeoProperties properties, Clock clock,
                        CurrentUser currentUser) {
        this.alerts = alerts;
        this.recipients = recipients;
        this.nearbyDonorService = nearbyDonorService;
        this.properties = properties;
        this.clock = clock;
        this.currentUser = currentUser;
    }

    /**
     * stock.level.critical : alerte OPEN + destinataires, sauf si une alerte OPEN existe déjà pour
     * (centre, groupe). Créée même avec 0 destinataire.
     *
     * @return l'alerte créée, ou vide (anti-doublon)
     */
    @Transactional
    public Optional<EmergencyAlert> onStockCritical(UUID eventId, StockLevelCriticalPayload p) {
        validate(p);
        if (alerts.existsByCenterIdAndBloodGroupAndStatus(p.centerId(), p.bloodGroup(), AlertStatus.OPEN)) {
            log.info("Alerte OPEN deja presente pour le centre {} et le groupe {} : aucune nouvelle alerte (evenement {})",
                    p.centerId(), p.bloodGroup(), eventId);
            return Optional.empty();
        }
        Instant now = Instant.now(clock);
        EmergencyAlert alert = new EmergencyAlert();
        alert.setCenterId(p.centerId());
        alert.setCenterName(p.centerName());
        alert.setCenterLatitude(p.latitude());
        alert.setCenterLongitude(p.longitude());
        alert.setBloodGroup(p.bloodGroup());
        alert.setCompatibleGroups(new ArrayList<>(BloodCompatibility.compatibleDonorsFor(p.bloodGroup())));
        alert.setRadiusKm(properties.defaultRadiusKm());
        alert.setAvailableUnits(p.availableUnits());
        alert.setThreshold(p.threshold());
        alert.setStatus(AlertStatus.OPEN);
        alert.setSourceEventId(eventId);
        alert.setCreatedAt(now);

        List<NearbyDonorResponse> donors = nearbyDonorService.findCompatibleDonors(
                p.latitude(), p.longitude(), properties.defaultRadiusKm(), p.bloodGroup());
        donors.forEach(d -> alert.addRecipient(new AlertRecipient(d.donorId(), d.keycloakUsername(), d.distanceKm(), now)));

        EmergencyAlert saved = alerts.save(alert);
        log.info("Alerte {} creee : centre {} groupe {} ({} unites, seuil {}, detecte {}), {} destinataire(s)",
                saved.getId(), p.centerId(), p.bloodGroup(), p.availableUnits(), p.threshold(), p.detectedAt(),
                donors.size());
        return Optional.of(saved);
    }

    @Transactional(readOnly = true)
    public Page<AlertResponse> list(AlertStatus status, Pageable pageable) {
        Page<EmergencyAlert> page = status == null ? alerts.findAll(pageable) : alerts.findByStatus(status, pageable);
        return page.map(AlertMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public AlertDetailResponse get(Long id) {
        return AlertMapper.toDetail(find(id));
    }

    /** Seule transition OPEN → CLOSED ; sinon 409 INVALID_STATUS_TRANSITION. */
    @Transactional
    public AlertResponse updateStatus(Long id, AlertStatusUpdateRequest request) {
        EmergencyAlert alert = find(id);
        if (request.status() != AlertStatus.CLOSED) {
            throw new BusinessRuleException(INVALID_STATUS_TRANSITION,
                    "Seule la cloture (CLOSED) d'une alerte est permise, pas " + request.status());
        }
        if (alert.getStatus() != AlertStatus.OPEN) {
            throw new BusinessRuleException(INVALID_STATUS_TRANSITION,
                    "L'alerte " + id + " est deja " + alert.getStatus());
        }
        alert.setStatus(AlertStatus.CLOSED);
        alert.setClosedAt(Instant.now(clock));
        alert.setClosedReason(request.reason());
        EmergencyAlert saved = alerts.saveAndFlush(alert);
        log.info("Alerte {} cloturee", id);
        return AlertMapper.toResponse(saved);
    }

    /**
     * /geo/alerts/me (contrôle de propriété, contrat §4) : alertes OPEN dont le donneur connecté est
     * destinataire. L'identité vient uniquement du claim preferred_username du jeton, jamais d'un
     * paramètre. Claim absent → liste vide (log WARN). Le statut est filtré par la requête puis
     * revérifié ici : une alerte CLOSED n'est jamais renvoyée au donneur.
     */
    @Transactional(readOnly = true)
    public List<MyAlertResponse> myAlerts() {
        String username = currentUser.username();
        if (username == null || username.isBlank()) {
            log.warn("/geo/alerts/me : claim preferred_username absent du jeton (sub={}) : liste vide", currentUser.id());
            return List.of();
        }
        return recipients.findByUsernameAndAlertStatus(username, AlertStatus.OPEN).stream()
                .filter(r -> r.getAlert().getStatus() == AlertStatus.OPEN)
                .filter(r -> username.equals(r.getKeycloakUsername()))
                .map(AlertMapper::toMyAlert)
                .toList();
    }

    private EmergencyAlert find(Long id) {
        return alerts.findById(id).orElseThrow(() -> new ResourceNotFoundException("Alerte " + id + " introuvable"));
    }

    private static void validate(StockLevelCriticalPayload p) {
        if (p == null) {
            throw invalid("payload");
        }
        if (p.centerId() == null) {
            throw invalid("centerId");
        }
        if (p.centerName() == null || p.centerName().isBlank()) {
            throw invalid("centerName");
        }
        if (p.latitude() == null) {
            throw invalid("latitude");
        }
        if (p.longitude() == null) {
            throw invalid("longitude");
        }
        if (p.bloodGroup() == null) {
            throw invalid("bloodGroup");
        }
        if (p.availableUnits() == null) {
            throw invalid("availableUnits");
        }
        if (p.threshold() == null) {
            throw invalid("threshold");
        }
        if (p.detectedAt() == null) {
            throw invalid("detectedAt");
        }
    }

    private static BusinessRuleException invalid(String field) {
        return new BusinessRuleException(DonorLocationService.INVALID_EVENT_PAYLOAD,
                "stock.level.critical : champ obligatoire absent : " + field);
    }
}
