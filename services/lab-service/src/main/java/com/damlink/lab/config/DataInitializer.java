package com.damlink.lab.config;

import com.damlink.lab.domain.RejectionCategory;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import com.damlink.lab.domain.Analysis;
import com.damlink.lab.domain.BloodGroup;
import com.damlink.lab.domain.TestOutcome;
import com.damlink.lab.domain.TestResult;
import com.damlink.lab.repository.AnalysisRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Données de démonstration, uniquement en profil dev et seulement si la table est vide. */
@Component
@Profile("dev")
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final AnalysisRepository repository;

    public DataInitializer(AnalysisRepository repository) {
        this.repository = repository;
    }

    @Override
    public void run(String... args) {
        if (repository.count() > 0) {
            return;
        }
        // Prélevées il y a 2 jours : péremption toujours valable le jour de la démonstration.
        Instant collectedAt = Instant.now().minus(2, ChronoUnit.DAYS);

        // 1 : en attente, sans résultats
        repository.save(new Analysis("DL-2026-000001", 1L, 1L, BloodGroup.O_NEG, collectedAt));

        // 2 : en attente, résultats saisis, prête à être décidée
        Analysis ready = new Analysis("DL-2026-000002", 2L, 2L, BloodGroup.A_POS, collectedAt);
        ready.recordResults(new TestResult(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("14.2")), BloodGroup.A_POS);
        repository.save(ready);

        // 3 : déjà qualifiée
        Analysis qualified = new Analysis("DL-2026-000003", 3L, 3L, BloodGroup.B_POS, collectedAt);
        qualified.recordResults(new TestResult(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("13.5")), BloodGroup.B_POS);
        qualified.qualify();
        repository.save(qualified);

        // 4 : rejetée (test positif)
        Analysis rejected = new Analysis("DL-2026-000004", 4L, 4L, BloodGroup.AB_NEG, collectedAt);
        rejected.recordResults(new TestResult(TestOutcome.NEGATIVE, TestOutcome.POSITIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("12.8")), BloodGroup.AB_NEG);
        rejected.reject("Test VHB positif", RejectionCategory.MEDICAL);
        repository.save(rejected);

        log.info("Données de démonstration insérées : 4 analyses");
    }
}
