package com.damlink.transfusion.feign;

import com.damlink.transfusion.enums.BloodGroup;

import java.time.LocalDate;

/**
 * Sous-ensemble de {@code UnitResponse} de stock-service (contrat MS4 §3) : memes noms et types,
 * seulement les champs utiles a MS5. Jackson ignore les champs supplementaires (configuration Boot).
 */
public record StockUnitResponse(
        String code,
        BloodGroup bloodGroup,
        String productType,
        String status,
        LocalDate expiryDate,
        boolean expired,
        Long deliveredToHospitalId
) {}
