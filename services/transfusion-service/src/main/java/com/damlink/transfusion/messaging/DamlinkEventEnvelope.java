package com.damlink.transfusion.messaging;

import java.time.Instant;
import java.util.UUID;

public record DamlinkEventEnvelope<T>(
        String eventId,
        String type,
        int version,
        Instant occurredAt,
        String source,
        T payload
) {
    public static <T> DamlinkEventEnvelope<T> of(String type, T payload) {
        return new DamlinkEventEnvelope<>(
                UUID.randomUUID().toString(), type, 1, Instant.now(), "transfusion-service", payload
        );
    }
}
