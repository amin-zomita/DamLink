package com.damlink.lab.dto;

import com.damlink.lab.domain.BloodGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;

public record CreateAnalysisRequest(
        @NotBlank
        @Pattern(regexp = "^DL-\\d{4}-\\d{6}$", message = "format attendu : DL-AAAA-NNNNNN") String bagCode,
        @NotNull Long donationId,
        @NotNull Long donorId,
        @NotNull BloodGroup bloodGroup,
        @NotNull @PastOrPresent Instant collectedAt) {
}
