package com.damlink.geo.messaging.event;

import com.damlink.geo.domain.BloodGroup;

import java.time.Instant;

/**
 * Payload de stock.level.critical (producteur MS4, events.md §4.6, contrat §7.1). Types encadrés :
 * un champ absent reste null et est refusé (INVALID_EVENT_PAYLOAD) ; les champs inconnus
 * (productType...) sont ignorés par Jackson.
 */
public record StockLevelCriticalPayload(Long centerId, String centerName, Double latitude, Double longitude,
                                        BloodGroup bloodGroup, Integer availableUnits, Integer threshold,
                                        Instant detectedAt) {
}
