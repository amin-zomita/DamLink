package com.damlink.stock.dto;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.UnitStatus;

import java.time.Instant;
import java.time.LocalDate;

/** Unité exposée par l'API (contrat §3) ; expired est calculé dans le fuseau Africa/Tunis. */
public record UnitResponse(Long id, String code, Long donationId, BloodGroup bloodGroup, ProductType productType,
                           Instant collectedAt, Instant qualifiedAt, LocalDate expiryDate, boolean expired,
                           UnitStatus status, Long centerId, String centerCode, Long deliveredToHospitalId,
                           Instant updatedAt) {
}
