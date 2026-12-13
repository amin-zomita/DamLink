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
            d1.setEmail("donor1@damlink.test");
            d1.setCin("87654321");
            d1.setBloodGroup(BloodGroup.O_NEG);
            d1.setCity("Tunis");
            d1.setLatitude(36.8065);
            d1.setLongitude(10.1815);
            d1.setStatus(DonorStatus.ELIGIBLE);
            donorRepository.save(d1);

            Donor d2 = new Donor();
            d2.setKeycloakUsername("donor2");
            d2.setFullName("Salma Trabelsi");
            d2.setEmail("donor2@damlink.test");
            d2.setCin("11223344");
            d2.setBloodGroup(BloodGroup.A_POS);
            d2.setCity("Sfax");
            d2.setLatitude(34.7406);
            d2.setLongitude(10.7603);
            d2.setStatus(DonorStatus.DEFERRED);
            Donor saved2 = donorRepository.save(d2);

            Deferral def = new Deferral();
            def.setDonor(saved2);
            def.setReason("Traitement médical temporaire");
            def.setStartDate(LocalDate.now().minusDays(2));
            def.setEndDate(LocalDate.now().plusDays(14));
            def.setPermanent(false);
            deferralRepository.save(def);
        };
    }
}