package com.damlink.stock.dto;

import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.UnitStatus;

import java.time.Instant;

/** Ligne du journal des mouvements d'une unité (contrat §3). */
public record MovementResponse(Long id, String unitCode, MovementType type, UnitStatus fromStatus, UnitStatus toStatus,
                               Long orderId, String reason, String actor, Instant occurredAt) {
}
