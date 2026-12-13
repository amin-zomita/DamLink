package com.damlink.transfusion.dto;

import com.damlink.transfusion.enums.BloodGroup;
import java.time.LocalDate;

public record StockUnitResponse(
        String code,
        BloodGroup bloodGroup,
        String status,
        Long hospitalId,
        LocalDate expirationDate
) {}