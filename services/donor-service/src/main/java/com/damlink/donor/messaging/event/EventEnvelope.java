package com.damlink.donor.messaging.event;

import java.time.Instant;
import java.util.UUID;

/** Enveloppe commune de tous les événements (guide §12.2, docs/contracts/events.md §1). */
public record EventEnvelope<T>(UUID eventId, String type, int version, Instant occurredAt, String source, T payload) {

    /** occurredAt est fourni par l'appelant : même valeur que dans le payload (contrat §4.1). */
    public static <T> EventEnvelope<T> of(String type, String source, Instant occurredAt, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, occurredAt, source, payload);
    }
}
