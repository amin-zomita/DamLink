package com.damlink.geo.config;

import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.DonorLocation;
import com.damlink.geo.repository.DonorLocationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Données de démonstration (guide §8, contrat §10) : profil dev uniquement, et seulement si
 * donor_locations est vide. Aucune alerte initiale : les alertes naissent d'un stock.level.critical.
 * 9001 et 9002 n'existent que dans MS7 (plage 9000+ réservée aux donneurs de test).
 */
@Component
@Profile("dev")
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final DonorLocationRepository donorLocations;
    private final Clock clock;

    public DataInitializer(DonorLocationRepository donorLocations, Clock clock) {
        this.donorLocations = donorLocations;
        this.clock = clock;
    }

    @Override
    public void run(String... args) {
        if (donorLocations.count() > 0) {
            log.info("Donnees de demonstration deja presentes : aucune insertion");
            return;
        }
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.now(clock);
        donorLocations.saveAll(List.of(
                donor(1L, "donor1", BloodGroup.O_NEG, true, null, 36.8335, 10.1815, now),
                // donor2 est ajourné dans MS1 (fin à 14 jours) : même état ici (demo-data.md §2)
                donor(2L, "donor2", BloodGroup.A_POS, false, today.plusDays(15), 36.8065, 10.2488, now),
                donor(9001L, null, BloodGroup.O_NEG, true, null, 34.7406, 10.7603, now),
                donor(9002L, null, BloodGroup.O_NEG, false, today.plusDays(30), 36.8200, 10.1700, now)));
        log.info("4 donneurs de demonstration inseres (1 donor1, 2 donor2, 9001 Sfax, 9002 non eligible)");
    }

    private static DonorLocation donor(Long id, String username, BloodGroup group, boolean eligible,
                                       LocalDate nextEligibleDate, double lat, double lon, Instant now) {
        DonorLocation d = new DonorLocation(id);
        d.setKeycloakUsername(username);
        d.setBloodGroup(group);
        d.setEligible(eligible);
        d.setNextEligibleDate(nextEligibleDate);
        d.setLatitude(lat);
        d.setLongitude(lon);
        d.setLastEventAt(now);
        d.setUpdatedAt(now);
        return d;
    }
}
