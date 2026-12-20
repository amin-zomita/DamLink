package com.damlink.collection.messaging;

import java.time.Instant;
import java.util.UUID;

/** Enveloppe standard des événements DamLink (voir docs/contracts/events.md). */
public record DonationCollectedEvent(
        UUID eventId,
        String type,
        int version,
        Instant occurredAt,
        String source,
        DonationCollectedPayload payload
) {
}
