package com.damlink.lab.messaging.event;

import java.time.Instant;

/** Payload proposé à MS5 : seul unitCode est indispensable à MS3. */
public record TransfusionReactionPayload(Long transfusionId, String unitCode, String reactionType,
                                         String severity, Instant reportedAt) {
}
