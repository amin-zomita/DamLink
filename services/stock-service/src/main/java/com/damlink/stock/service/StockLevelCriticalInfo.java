package com.damlink.stock.service;

import com.damlink.stock.domain.BloodGroup;

import java.time.Instant;

/**
 * Franchissement vers le bas du seuil critique : mêmes champs que le payload de
 * stock.level.critical (contrat §6), repris tel quel par EventStockLevelNotifier.
 */
public record StockLevelCriticalInfo(Long centerId, String centerName, double latitude, double longitude,
                                     BloodGroup bloodGroup, int availableUnits, int threshold, Instant detectedAt) {
}
