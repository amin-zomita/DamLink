package com.damlink.template.config;

import com.damlink.template.domain.Sample;
import com.damlink.template.repository.SampleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;

/** Données de démonstration (guide §8) : profil dev uniquement, et seulement si la table est vide. */
@Component
@Profile("dev")
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final SampleRepository sampleRepository;

    public DataInitializer(SampleRepository sampleRepository) {
        this.sampleRepository = sampleRepository;
    }

    @Override
    public void run(String... args) {
        if (sampleRepository.count() > 0) {
            log.info("Donnees de demonstration deja presentes : aucune insertion");
            return;
        }
        sampleRepository.saveAll(List.of(
                new Sample("demo-1", "Premier sample de demonstration"),
                new Sample("demo-2", "Second sample de demonstration")));
        log.info("2 samples de demonstration inseres");
    }
}
