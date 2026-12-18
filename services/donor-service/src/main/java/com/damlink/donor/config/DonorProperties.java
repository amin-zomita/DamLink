package com.damlink.donor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Paramètres métier (contrat §5).
 *
 * @param minDaysBetweenDonations délai minimal entre deux dons, en jours
 * @param rejectionDeferralDays  ajournement de précaution après le rejet d'une poche pour motif médical, en jours
 */
@ConfigurationProperties(prefix = "damlink.donor")
public record DonorProperties(@DefaultValue("56") int minDaysBetweenDonations,
                              @DefaultValue("180") int rejectionDeferralDays) {}
