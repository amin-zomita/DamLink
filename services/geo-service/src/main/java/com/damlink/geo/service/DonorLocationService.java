package com.damlink.geo.service;

import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.DonorLocation;
import com.damlink.geo.exception.BusinessRuleException;
import com.damlink.geo.messaging.event.DonorSnapshotPayload;
import com.damlink.geo.repository.DonorLocationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Copie locale des donneurs (contrat §7.2) : upsert par donorId à partir de l'état courant publié
 * par MS1, protégé contre le désordre par lastEventAt.
 */
@Service
public class DonorLocationService {

    public static final String INVALID_EVENT_PAYLOAD = "INVALID_EVENT_PAYLOAD";

    private static final Logger log = LoggerFactory.getLogger(DonorLocationService.class);

    private final DonorLocationRepository donorLocations;
    private final Clock clock;

    public DonorLocationService(DonorLocationRepository donorLocations, Clock clock) {
        this.donorLocations = donorLocations;
        this.clock = clock;
    }

    /**
     * Applique un événement donor.*.
     *
     * @param eventType         clé de routage (donor.registered, donor.updated, donor.eligibility.changed)
     * @param bloodGroupRequired false pour donor.eligibility.changed (bloodGroup toléré absent)
     */
    @Transactional
    public void applySnapshot(String eventType, DonorSnapshotPayload p, boolean bloodGroupRequired) {
        validate(eventType, p, bloodGroupRequired);
        Optional<DonorLocation> existing = donorLocations.findById(p.donorId());

        if (existing.isPresent() && p.occurredAt().isBefore(existing.get().getLastEventAt())) {
            log.info("{} donneur {} : occurredAt {} anterieur au dernier applique {}, ignore",
                    eventType, p.donorId(), p.occurredAt(), existing.get().getLastEventAt());
            return;
        }
        if (existing.isEmpty() && p.bloodGroup() == null) {
            log.warn("{} pour le donneur inconnu {} sans bloodGroup : acquitte sans effet", eventType, p.donorId());
            return;
        }

        DonorLocation donor = existing.orElseGet(() -> new DonorLocation(p.donorId()));
        BloodGroup bloodGroup = p.bloodGroup() != null ? p.bloodGroup() : donor.getBloodGroup();
        donor.setKeycloakUsername(p.keycloakUsername());
        donor.setBloodGroup(bloodGroup);
        boolean hasPosition = p.latitude() != null && p.longitude() != null;
        donor.setLatitude(hasPosition ? p.latitude() : null);
        donor.setLongitude(hasPosition ? p.longitude() : null);
        donor.setEligible(p.eligible());
        donor.setNextEligibleDate(p.nextEligibleDate());
        donor.setLastEventAt(p.occurredAt());
        donor.setUpdatedAt(Instant.now(clock));
        donorLocations.save(donor);
        log.info("{} donneur {} {} (eligible={}, position={})", eventType, p.donorId(),
                existing.isPresent() ? "mis a jour" : "cree", p.eligible(), hasPosition);
    }

    private static void validate(String eventType, DonorSnapshotPayload p, boolean bloodGroupRequired) {
        if (p == null) {
            throw invalid(eventType, "payload");
        }
        if (p.donorId() == null) {
            throw invalid(eventType, "donorId");
        }
        if (p.eligible() == null) {
            throw invalid(eventType, "eligible");
        }
        if (p.occurredAt() == null) {
            throw invalid(eventType, "occurredAt");
        }
        if (bloodGroupRequired && p.bloodGroup() == null) {
            throw invalid(eventType, "bloodGroup");
        }
    }

    private static BusinessRuleException invalid(String eventType, String field) {
        return new BusinessRuleException(INVALID_EVENT_PAYLOAD, eventType + " : champ obligatoire absent : " + field);
    }
}
