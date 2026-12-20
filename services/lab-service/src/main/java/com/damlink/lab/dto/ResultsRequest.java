package com.damlink.lab.dto;

import com.damlink.lab.domain.BloodGroup;
import com.damlink.lab.domain.TestOutcome;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record ResultsRequest(
        @NotNull TestOutcome hiv,
        @NotNull TestOutcome hbv,
        @NotNull TestOutcome hcv,
        @NotNull TestOutcome syphilis,
        @NotNull @DecimalMin("3.0") @DecimalMax("25.0") BigDecimal hemoglobin,
        @NotNull BloodGroup confirmedBloodGroup) {
}
