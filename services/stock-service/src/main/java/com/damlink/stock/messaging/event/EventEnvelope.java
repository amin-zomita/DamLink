package com.damlink.stock.messaging.event;

import java.time.Instant;
import java.util.UUID;

/** Enveloppe commune de tous les événements (guide §12.2, docs/contracts/events.md §1). */
public record EventEnvelope<T>(UUID eventId, String type, int version, Instant occurredAt, String source, T payload) {

    public static <T> EventEnvelope<T> of(String type, String source, T payload) {
        return of(type, source, Instant.now(), payload);
    }

    /** Variante avec le moment du fait métier (stock.level.critical : occurredAt = detectedAt, contrat §6). */
    public static <T> EventEnvelope<T> of(String type, String source, Instant occurredAt, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, occurredAt, source, payload);
    }
}
