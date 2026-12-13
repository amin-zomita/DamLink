package com.damlink.lab.messaging.event;

import java.time.Instant;

public record BagRejectedPayload(Long analysisId, String bagCode, Long donationId, Long donorId,
                                 String reason, Instant rejectedAt) {
}
