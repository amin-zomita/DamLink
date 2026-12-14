package com.damlink.donor.messaging.event;

import java.time.Instant;

/** Payload de bag.rejected, défini par MS3 (docs/contracts/events.md §4.5). */
public record BagRejectedPayload(Long analysisId, String bagCode, Long donationId, Long donorId,
                                 String reason, Instant rejectedAt) {
}
