package com.damlink.stock.messaging.event;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.ProductType;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Payload de bag.qualified (proposition du consommateur MS4, contrat §7, à confirmer par MS3).
 * productType, expiryDate et storageCenterId sont facultatifs : valeurs par défaut appliquées par
 * UnitService.addQualifiedUnit. Les champs inconnus sont ignorés (règle d'évolution, events.md §5).
 */
public record BagQualifiedPayload(String bagCode, Long donationId, BloodGroup bloodGroup, ProductType productType,
                                  Instant collectedAt, Instant qualifiedAt, LocalDate expiryDate,
                                  Long storageCenterId) {
}
