package com.damlink.transfusion.messaging;

import java.time.Instant;

public record TransfusionRecordedEvent(
        String eventId,
        String eventType,
        Instant timestamp,
        String unitCode,
        Long hospitalId,
        Long transfusionId
) {}