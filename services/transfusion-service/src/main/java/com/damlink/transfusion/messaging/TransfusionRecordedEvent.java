package com.damlink.transfusion.messaging;

import java.time.Instant;

public record TransfusionRecordedEvent(
        Long transfusionId,
        String unitCode,
        Long hospitalId,
        Instant transfusedAt
) {}
