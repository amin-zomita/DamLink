package com.damlink.lab.dto;

import com.damlink.lab.domain.BloodGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record CreateAnalysisRequest(
        @NotBlank @Size(max = 40) String bagCode,
        @NotNull Long donationId,
        @NotNull Long donorId,
        @NotNull BloodGroup bloodGroup,
        Instant collectedAt) {
}
