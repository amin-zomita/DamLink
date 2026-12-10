package com.damlink.stock.messaging.event;

import com.damlink.stock.domain.BloodGroup;

import java.time.Instant;

/**
 * Payload de stock.level.critical, fixé le 09/12 (contrat §6, identique au contrat MS7) : 8 champs,
 * ni nom ni type ne changent sans version 2.
 */
public record StockLevelCriticalPayload(Long centerId, String centerName, double latitude, double longitude,
                                        BloodGroup bloodGroup, int availableUnits, int threshold,
                                        Instant detectedAt) {
}
