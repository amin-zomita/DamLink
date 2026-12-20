package com.damlink.lab.messaging.event;

import com.damlink.lab.domain.RejectionCategory;
import java.time.Instant;

/** Payload de bag.rejected (docs/contracts/events.md §4.5) : catégorie du motif, aucun résultat de test. */
public record BagRejectedPayload(Long analysisId, String bagCode, Long donationId, Long donorId,
                                 String reason, RejectionCategory reasonCategory, Instant rejectedAt) {
}
