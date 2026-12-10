package com.damlink.geo.repository;

import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.domain.BloodCompatibility;
import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.DonorLocation;
import com.damlink.geo.domain.EmergencyAlert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Requête de proximité (plan B cube/earthdistance) et index unique partiel, contre la base locale
 * damlink_geo (profil it, guide §13.2). Exclu de mvnw test (suffixe IT) ; lancement :
 * .\mvnw.cmd test "-Dtest=DonorLocationRepositoryIT" "-Dsurefire.failIfNoSpecifiedTests=false"
 * Chaque test tourne dans une transaction annulée à la fin : la base n'est pas modifiée.
 */
@DataJpaTest(properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("it")
class DonorLocationRepositoryIT {

    private static final double TUNIS_LAT = 36.8065;
    private static final double TUNIS_LON = 10.1815;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    /** Centre fictif, distinct des centres de démonstration, pour ne pas croiser une vraie alerte OPEN. */
    private static final long TEST_CENTER = 999_001L;

    @Autowired
    private DonorLocationRepository donorLocations;
    @Autowired
    private EmergencyAlertRepository alerts;

    @BeforeEach
    void demoDonors() {
        // Données du contrat §10, dans la transaction du test (annulée à la fin)
        donorLocations.deleteAllInBatch();
        donorLocations.saveAll(List.of(
                donor(1L, "donor1", BloodGroup.O_NEG, true, null, 36.8335, 10.1815),
                donor(2L, "donor2", BloodGroup.A_POS, true, null, 36.8065, 10.2488),
                donor(9001L, null, BloodGroup.O_NEG, true, null, 34.7406, 10.7603),
                donor(9002L, null, BloodGroup.O_NEG, false, TODAY.plusDays(30), 36.8200, 10.1700),
                donor(9003L, null, BloodGroup.O_NEG, true, null, null, null)));
        donorLocations.flush();
    }

    @Test
    void findNearby_oNegAroundTunis_returnsDonor1Only() {
        List<NearbyDonorView> result = donorLocations.findNearby(TUNIS_LAT, TUNIS_LON, 10_000, groups(BloodGroup.O_NEG), TODAY, 50);

        assertThat(result).extracting(NearbyDonorView::getDonorId).containsExactly(1L);
        NearbyDonorView donor1 = result.get(0);
        assertThat(donor1.getKeycloakUsername()).isEqualTo("donor1");
        assertThat(donor1.getBloodGroup()).isEqualTo("O_NEG");
        assertThat(donor1.getDistanceKm()).isBetween(2.95, 3.05);
        assertThat(donor1.getNextEligibleDate()).isNull();
    }

    @Test
    void findNearby_aPosAroundTunis_returnsDonor1ThenDonor2_sortedByDistance() {
        List<NearbyDonorView> result = donorLocations.findNearby(TUNIS_LAT, TUNIS_LON, 10_000, groups(BloodGroup.A_POS), TODAY, 50);

        assertThat(result).extracting(NearbyDonorView::getDonorId).containsExactly(1L, 2L);
        assertThat(result.get(1).getDistanceKm()).isBetween(5.9, 6.1);
        assertThat(result.get(0).getDistanceKm()).isLessThan(result.get(1).getDistanceKm());
    }

    @Test
    void findNearby_excludesOutOfRadiusAndIneligible_unlessEligibilityDatePassed() {
        // rayon 300 km : 9001 (Sfax, ≈ 230 km) entre ; 9002 reste exclu (non éligible) ; 9003 sans position
        List<NearbyDonorView> wide = donorLocations.findNearby(TUNIS_LAT, TUNIS_LON, 300_000, groups(BloodGroup.O_NEG), TODAY, 50);
        assertThat(wide).extracting(NearbyDonorView::getDonorId).containsExactly(1L, 9001L);

        // 9002 éligible mais nextEligibleDate dans le futur : toujours exclu
        DonorLocation d9002 = donorLocations.findById(9002L).orElseThrow();
        d9002.setEligible(true);
        donorLocations.flush();
        assertThat(donorLocations.findNearby(TUNIS_LAT, TUNIS_LON, 10_000, groups(BloodGroup.O_NEG), TODAY, 50))
                .extracting(NearbyDonorView::getDonorId).containsExactly(1L);
        // ... et retenu (le plus proche, ≈ 1,8 km) une fois la date atteinte
        assertThat(donorLocations.findNearby(TUNIS_LAT, TUNIS_LON, 10_000, groups(BloodGroup.O_NEG), TODAY.plusDays(30), 50))
                .extracting(NearbyDonorView::getDonorId).containsExactly(9002L, 1L);
    }

    @Test
    void findNearby_respectsLimit() {
        assertThat(donorLocations.findNearby(TUNIS_LAT, TUNIS_LON, 10_000, groups(BloodGroup.AB_POS), TODAY, 1))
                .extracting(NearbyDonorView::getDonorId).containsExactly(1L);
    }

    @Test
    void partialUniqueIndex_secondOpenAlertRefused_newOneAcceptedAfterClose() {
        EmergencyAlert first = alerts.saveAndFlush(alert(AlertStatus.OPEN));
        first.setStatus(AlertStatus.CLOSED);
        first.setClosedAt(Instant.now());
        alerts.saveAndFlush(first);

        // après clôture, une nouvelle alerte OPEN pour le même couple est acceptée
        alerts.saveAndFlush(alert(AlertStatus.OPEN));
        assertThat(alerts.existsByCenterIdAndBloodGroupAndStatus(TEST_CENTER, BloodGroup.O_NEG, AlertStatus.OPEN)).isTrue();

        // une seconde alerte OPEN est refusée par ux_alert_open_center_group (dernière instruction : la
        // transaction PostgreSQL est ensuite inutilisable, puis annulée par le test)
        assertThatThrownBy(() -> alerts.saveAndFlush(alert(AlertStatus.OPEN)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static List<String> groups(BloodGroup needed) {
        return BloodCompatibility.compatibleDonorsFor(needed).stream().map(Enum::name).toList();
    }

    private static DonorLocation donor(Long id, String username, BloodGroup group, boolean eligible,
                                       LocalDate nextEligibleDate, Double lat, Double lon) {
        DonorLocation d = new DonorLocation(id);
        d.setKeycloakUsername(username);
        d.setBloodGroup(group);
        d.setEligible(eligible);
        d.setNextEligibleDate(nextEligibleDate);
        d.setLatitude(lat);
        d.setLongitude(lon);
        d.setLastEventAt(Instant.now());
        d.setUpdatedAt(Instant.now());
        return d;
    }

    private static EmergencyAlert alert(AlertStatus status) {
        EmergencyAlert a = new EmergencyAlert();
        a.setCenterId(TEST_CENTER);
        a.setCenterName("Centre de test IT");
        a.setCenterLatitude(TUNIS_LAT);
        a.setCenterLongitude(TUNIS_LON);
        a.setBloodGroup(BloodGroup.O_NEG);
        a.setCompatibleGroups(new ArrayList<>(List.of(BloodGroup.O_NEG)));
        a.setRadiusKm(10);
        a.setAvailableUnits(4);
        a.setThreshold(10);
        a.setStatus(status);
        a.setSourceEventId(UUID.randomUUID());
        a.setCreatedAt(Instant.now());
        return a;
    }
}
