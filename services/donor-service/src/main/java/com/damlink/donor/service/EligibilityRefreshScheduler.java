package com.damlink.donor.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Contrôle périodique de l'éligibilité (contrat §4.1) : détecte les fins de délai et d'ajournement.
 * La boucle est ici, hors de DonorService, pour que chaque appel passe par le proxy Spring :
 * un donneur = une transaction, et l'échec de l'un n'empêche pas de traiter les autres.
 */
@Component
@Profile("!test")
public class EligibilityRefreshScheduler {

    private static final Logger log = LoggerFactory.getLogger(EligibilityRefreshScheduler.class);

    private final DonorService donorService;

    public EligibilityRefreshScheduler(DonorService donorService) {
        this.donorService = donorService;
    }

    @Scheduled(initialDelayString = "${damlink.donor.eligibility-refresh.initial-delay:PT1M}",
            fixedDelayString = "${damlink.donor.eligibility-refresh.fixed-delay:PT1H}")
    public void refreshEligibilities() {
        int failures = 0;
        for (Long donorId : donorService.findAllDonorIds()) {
            try {
                donorService.refreshEligibility(donorId);
            } catch (RuntimeException ex) {
                failures++;
                log.error("Echec du controle d'eligibilite du donneur {}", donorId, ex);
            }
        }
        log.debug("Controle d'eligibilite termine ({} echec(s))", failures);
    }
}
