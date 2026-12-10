package com.damlink.stock.mapper;

import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.dto.MovementResponse;
import com.damlink.stock.dto.UnitResponse;
import com.damlink.stock.domain.StockMovement;

import java.time.LocalDate;

/** Conversion unité / mouvement -> DTO ; « aujourd'hui » est fourni par l'appelant (StockClock). */
public final class UnitMapper {

    private UnitMapper() {
    }

    public static UnitResponse toResponse(BloodUnit unit, LocalDate today) {
        return new UnitResponse(unit.getId(), unit.getCode(), unit.getDonationId(), unit.getBloodGroup(),
                unit.getProductType(), unit.getCollectedAt(), unit.getQualifiedAt(), unit.getExpiryDate(),
                unit.getExpiryDate().isBefore(today), unit.getStatus(), unit.getCenter().getId(),
                unit.getCenter().getCode(), unit.getDeliveredToHospitalId(), unit.getUpdatedAt());
    }

    public static MovementResponse toResponse(StockMovement movement) {
        return new MovementResponse(movement.getId(), movement.getUnitCode(), movement.getType(),
                movement.getFromStatus(), movement.getToStatus(), movement.getOrderId(), movement.getReason(),
                movement.getActor(), movement.getOccurredAt());
    }
}
