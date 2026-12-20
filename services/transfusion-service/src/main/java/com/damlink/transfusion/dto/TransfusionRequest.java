package com.damlink.transfusion.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record TransfusionRequest(
        @NotNull Long patientId,
        @NotBlank String unitCode,
        @NotBlank String nurseName,
        String notes
) {}