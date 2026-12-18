package com.damlink.donor.config;

import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Deferral;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.domain.DonorStatus;
import com.damlink.donor.repository.DeferralRepository;
import com.damlink.donor.repository.DonorRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.time.LocalDate;

/**
 * Données de démonstration (docs/contracts/demo-data.md). Ne publie aucun événement : l'état publié est
 * renseigné avec l'état réel, pour que le contrôle périodique ne publie rien non plus.
 */
@Configuration
@Profile("!test")
public class DataInitializer {

    @Bean
    CommandLineRunner seedDonors(DonorRepository donorRepository, DeferralRepository deferralRepository) {
        return args -> {
            if (donorRepository.count() > 0) {
                return;
            }

            Donor d1 = new Donor();
            // Rattachement par login Keycloak ; le "sub" sera enregistré au premier appel
            d1.setKeycloakUsername("donor1");
            d1.setFullName("Youssef Ben Ali");
            d1.setEmail("donor1@damlink.local");
            d1.setCin("87654321");
            d1.setBloodGroup(BloodGroup.O_NEG);
            d1.setCity("Tunis");
            d1.setLatitude(36.8335);
            d1.setLongitude(10.1815);
            d1.setStatus(DonorStatus.ELIGIBLE);
            d1.setPublishedEligible(true);
            donorRepository.save(d1);

            LocalDate today = BusinessDates.today();
            LocalDate deferralEnd = today.plusDays(14);

            Donor d2 = new Donor();
            d2.setKeycloakUsername("donor2");
            d2.setFullName("Salma Trabelsi");
            d2.setEmail("donor2@damlink.local");
            d2.setCin("11223344");
            d2.setBloodGroup(BloodGroup.A_POS);
            d2.setCity("Tunis");
            d2.setLatitude(36.8065);
            d2.setLongitude(10.2488);
            d2.setStatus(DonorStatus.DEFERRED);
            d2.setPublishedEligible(false);
            d2.setPublishedNextEligibleDate(deferralEnd.plusDays(1));
            Donor saved2 = donorRepository.save(d2);

            Deferral def = new Deferral();
            def.setDonor(saved2);
            def.setReason("Traitement médical temporaire");
            def.setStartDate(today.minusDays(2));
            def.setEndDate(deferralEnd);
            def.setPermanent(false);
            deferralRepository.save(def);
        };
    }
}