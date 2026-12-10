package com.damlink.geo.support;

import com.damlink.geo.domain.AlertRecipient;
import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.domain.BloodCompatibility;
import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.EmergencyAlert;
import com.damlink.geo.messaging.event.DonorSnapshotPayload;
import com.damlink.geo.messaging.event.StockLevelCriticalPayload;
import com.damlink.geo.repository.NearbyDonorView;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.UUID;

/** Données de test communes (centre 1 Tunis, donneurs du contrat §10). */
public final class TestData {

    public static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    public static final double TUNIS_LAT = 36.8065;
    public static final double TUNIS_LON = 10.1815;

    private TestData() {
    }

    public static StockLevelCriticalPayload critical(BloodGroup group) {
        return new StockLevelCriticalPayload(1L, "CNTS Tunis", TUNIS_LAT, TUNIS_LON, group, 4, 10,
                Instant.parse("2026-12-10T09:59:00Z"));
    }

    public static DonorSnapshotPayload snapshot(Long donorId, BloodGroup group, Double lat, Double lon,
                                                Boolean eligible, Instant occurredAt) {
        return new DonorSnapshotPayload(donorId, "donor" + donorId, group, lat, lon, eligible, null, occurredAt);
    }

    public static EmergencyAlert alert(Long id, AlertStatus status) {
        EmergencyAlert a = new EmergencyAlert();
        ReflectionTestUtils.setField(a, "id", id);
        a.setCenterId(1L);
        a.setCenterName("CNTS Tunis");
        a.setCenterLatitude(TUNIS_LAT);
        a.setCenterLongitude(TUNIS_LON);
        a.setBloodGroup(BloodGroup.O_NEG);
        a.setCompatibleGroups(new ArrayList<>(BloodCompatibility.compatibleDonorsFor(BloodGroup.O_NEG)));
        a.setRadiusKm(10);
        a.setAvailableUnits(4);
        a.setThreshold(10);
        a.setStatus(status);
        a.setSourceEventId(UUID.randomUUID());
        a.setCreatedAt(NOW);
        a.addRecipient(new AlertRecipient(1L, "donor1", 3.01, NOW));
        return a;
    }

    public static NearbyDonorView view(long donorId, String username, BloodGroup group, double distanceKm,
                                       LocalDate nextEligibleDate) {
        return new NearbyDonorView() {
            public Long getDonorId() { return donorId; }
            public String getKeycloakUsername() { return username; }
            public String getBloodGroup() { return group.name(); }
            public LocalDate getNextEligibleDate() { return nextEligibleDate; }
            public Double getDistanceKm() { return distanceKm; }
        };
    }
}
