package com.damlink.lab.messaging.event;

import java.time.Instant;
import java.util.UUID;

/** Enveloppe commune à tous les événements DamLink. */
public record EventEnvelope<T>(UUID eventId, String type, int version, Instant occurredAt, String source, T payload) {

    public static final String SOURCE = "lab-service";

    public static <T> EventEnvelope<T> of(String type, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), SOURCE, payload);
    }
}
