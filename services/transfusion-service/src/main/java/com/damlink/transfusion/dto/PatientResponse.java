package com.damlink.transfusion.dto;

import com.damlink.transfusion.enums.BloodGroup;
import java.time.Instant;

public record PatientResponse(
        Long id,
        String anonymousCode,
        BloodGroup bloodGroup,
        Integer birthYear,
        Long hospitalId,
        Instant createdAt
) {}