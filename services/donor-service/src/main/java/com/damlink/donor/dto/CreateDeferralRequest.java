package com.damlink.donor.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

// 255 = longueur de la colonne deferrals.reason
public record CreateDeferralRequest(
        @NotBlank @Size(max = 255) String reason,
        LocalDate startDate,
        LocalDate endDate,
        boolean permanent) {}