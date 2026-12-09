package com.damlink.template.messaging.event;

import java.time.Instant;
import java.util.UUID;

/** Enveloppe commune de tous les événements (guide §12.2, docs/contracts/events.md §1). */
public record EventEnvelope<T>(UUID eventId, String type, int version, Instant occurredAt, String source, T payload) {

    public static <T> EventEnvelope<T> of(String type, String source, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), source, payload);
    }
}
