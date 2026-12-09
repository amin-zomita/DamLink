package com.damlink.transfusion.messaging;

public record TransfusionRecordedEvent(
        Long transfusionId,
        String unitCode,
        Long hospitalId,
        Long patientId
) {}
