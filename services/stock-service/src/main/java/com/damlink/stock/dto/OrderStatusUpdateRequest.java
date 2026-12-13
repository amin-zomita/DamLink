package com.damlink.stock.dto;

import com.damlink.stock.domain.OrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** PATCH /orders/{id}/status ; le caractère obligatoire du motif dépend de la transition (contrôlé dans le service). */
public record OrderStatusUpdateRequest(@NotNull OrderStatus status, @Size(max = 500) String reason) {
}
