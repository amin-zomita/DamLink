package com.damlink.donor.dto;

import java.time.LocalDate;

public record DeferralResponse(
        Long id,
        Long donorId,
        String reason,
        LocalDate startDate,
        LocalDate endDate,
        boolean permanent) {}