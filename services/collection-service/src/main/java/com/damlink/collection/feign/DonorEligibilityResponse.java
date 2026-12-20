package com.damlink.collection.feign;

import java.time.LocalDate;

/**
 * Réponse de MS1 GET /api/v1/donors/me/eligibility (contrat donor-service §2.2).
 */
public record DonorEligibilityResponse(
        Long donorId,
        boolean eligible,
        String reason,
        LocalDate nextEligibleDate
) {
}
