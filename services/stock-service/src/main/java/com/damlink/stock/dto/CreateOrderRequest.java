package com.damlink.stock.dto;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.Urgency;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /orders (contrat §3). Pas de hospitalId : il vient du claim hospital_id.
 * centerId absent : damlink.stock.default-center-id.
 */
public record CreateOrderRequest(@NotNull BloodGroup bloodGroup, @NotNull ProductType productType,
                                 @Min(1) @Max(50) int quantity, @NotNull Urgency urgency,
                                 Long centerId, @Size(max = 500) String note) {
}
