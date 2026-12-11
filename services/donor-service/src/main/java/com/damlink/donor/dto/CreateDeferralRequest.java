package com.damlink.donor.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;

public record CreateDeferralRequest(
        @NotBlank String reason,
        LocalDate startDate,
        LocalDate endDate,
        boolean permanent) {}