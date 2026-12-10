package com.damlink.stock.dto;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.Urgency;

import java.time.Instant;
import java.util.List;

/** Commande exposée par l'API, avec ses lignes (contrat §3). */
public record OrderResponse(Long id, Long hospitalId, Long centerId, BloodGroup bloodGroup, ProductType productType,
                            int quantity, Urgency urgency, OrderStatus status, String statusReason, String note,
                            List<OrderLineResponse> lines, Instant createdAt, Instant reservedAt,
                            Instant deliveredAt, Instant updatedAt) {
}
