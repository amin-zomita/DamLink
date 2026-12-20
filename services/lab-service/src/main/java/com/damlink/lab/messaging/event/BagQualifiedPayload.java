package com.damlink.lab.messaging.event;

import com.damlink.lab.domain.BloodGroup;
import com.damlink.lab.domain.ProductType;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Payload de bag.qualified : exactement les champs du contrat stock-service §7 (MS4).
 * storageCenterId est facultatif : MS3 ne connaît pas les centres, il reste absent du JSON et MS4
 * applique son centre par défaut.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BagQualifiedPayload(String bagCode, Long donationId, BloodGroup bloodGroup, ProductType productType,
                                  Instant collectedAt, Instant qualifiedAt, LocalDate expiryDate,
                                  Long storageCenterId) {
}
