package com.damlink.donor.messaging.event;

import java.time.Instant;

/**
 * Payload de bag.rejected, défini par MS3 (docs/contracts/events.md §4.5). reasonCategory est lue en
 * texte : une valeur absente ou inconnue ne doit pas bloquer l'ajournement de précaution.
 */
public record BagRejectedPayload(Long analysisId, String bagCode, Long donationId, Long donorId,
                                 String reason, String reasonCategory, Instant rejectedAt) {

    public static final String MEDICAL = "MEDICAL";
    public static final String TECHNICAL = "TECHNICAL";
}
