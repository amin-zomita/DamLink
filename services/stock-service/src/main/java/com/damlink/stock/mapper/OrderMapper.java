package com.damlink.stock.mapper;

import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.OrderLine;
import com.damlink.stock.dto.OrderLineResponse;
import com.damlink.stock.dto.OrderResponse;

import java.util.List;

/** Conversion commande + lignes -> DTO (les lignes sont chargées par le service). */
public final class OrderMapper {

    private OrderMapper() {
    }

    public static OrderResponse toResponse(HospitalOrder order, List<OrderLine> lines) {
        List<OrderLineResponse> lineResponses = lines.stream()
                .map(l -> new OrderLineResponse(l.getUnit().getCode(), l.getUnit().getExpiryDate()))
                .toList();
        return new OrderResponse(order.getId(), order.getHospitalId(), order.getCenterId(), order.getBloodGroup(),
                order.getProductType(), order.getQuantity(), order.getUrgency(), order.getStatus(),
                order.getStatusReason(), order.getNote(), lineResponses, order.getCreatedAt(), order.getReservedAt(),
                order.getDeliveredAt(), order.getUpdatedAt());
    }
}
