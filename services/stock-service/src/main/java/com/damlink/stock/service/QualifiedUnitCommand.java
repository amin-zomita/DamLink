package com.damlink.stock.service;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.ProductType;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Entrée en stock d'une poche qualifiée : champs du payload proposé de bag.qualified (contrat §7).
 * productType, expiryDate et storageCenterId sont facultatifs (valeurs par défaut du contrat).
 * Construit en S-2 par le consommateur de bag.qualified.
 */
public record QualifiedUnitCommand(String bagCode, Long donationId, BloodGroup bloodGroup, ProductType productType,
                                   Instant collectedAt, Instant qualifiedAt, LocalDate expiryDate,
                                   Long storageCenterId) {
}
