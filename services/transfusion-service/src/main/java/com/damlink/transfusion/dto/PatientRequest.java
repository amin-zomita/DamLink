package com.damlink.transfusion.dto;

import com.damlink.transfusion.enums.BloodGroup;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record PatientRequest(
        @NotBlank String anonymousCode,
        @NotNull BloodGroup bloodGroup,
        @NotNull @Min(1900) @Max(2026) Integer birthYear
) {}