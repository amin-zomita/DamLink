package com.damlink.stock.messaging.event;

import java.time.Instant;

/** Payload de transfusion.recorded (proposition du consommateur MS4, contrat §7, à confirmer par MS5). */
public record TransfusionRecordedPayload(Long transfusionId, String unitCode, Long hospitalId, Instant transfusedAt) {
}
