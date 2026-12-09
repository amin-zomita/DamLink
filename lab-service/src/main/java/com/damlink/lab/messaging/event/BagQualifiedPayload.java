package com.damlink.lab.messaging.event;

import com.damlink.lab.domain.BloodGroup;

import java.time.Instant;

public record BagQualifiedPayload(Long analysisId, String bagCode, Long donationId, Long donorId,
                                  BloodGroup bloodGroup, Instant collectedAt, Instant qualifiedAt) {
}
