package com.damlink.transfusion.config;

import com.damlink.transfusion.entity.Hospital;
import com.damlink.transfusion.repository.HospitalRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Données de démo (contrat MS5 §1.1) : hôpitaux 1 et 2, alignés sur les claims hospital_id
 * de hospital1 et hospital2 (demo-data.md §2). Créés seulement si la table hospitals est vide.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements ApplicationRunner {

    static final long EXPECTED_TUNIS_ID = 1L;
    static final long EXPECTED_SFAX_ID = 2L;

    private final HospitalRepository hospitalRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (hospitalRepository.count() > 0) {
            log.info("Table hospitals non vide : données de démo non créées");
            return;
        }
        Hospital tunis = hospitalRepository.save(Hospital.builder()
                .name("CHU démo Tunis")
                .city("Tunis")
                .address("Boulevard du 9 Avril, Tunis")
                .phone("+21671000001")
                .active(true)
                .build());
        Hospital sfax = hospitalRepository.save(Hospital.builder()
                .name("Hôpital démo Sfax")
                .city("Sfax")
                .address("Route El Ain, Sfax")
                .phone("+21674000002")
                .active(true)
                .build());
        if (tunis.getId() != EXPECTED_TUNIS_ID || sfax.getId() != EXPECTED_SFAX_ID) {
            // Les claims hospital_id des comptes de démo supposent les id 1 et 2 : à corriger à la main
            // (table recréée ou AUTO_INCREMENT remis à 1) avant les scénarios d'intégration.
            log.error("Hôpitaux de démo créés avec les id {} et {} au lieu de 1 et 2 : "
                            + "les claims hospital_id de hospital1/hospital2 ne correspondront pas. "
                            + "Vider la table hospitals et réinitialiser son AUTO_INCREMENT.",
                    tunis.getId(), sfax.getId());
        } else {
            log.info("Hôpitaux de démo créés : 1 = {}, 2 = {}", tunis.getName(), sfax.getName());
        }
    }
}
