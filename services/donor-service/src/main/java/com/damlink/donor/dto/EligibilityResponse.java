package com.damlink.donor.dto;

import java.time.LocalDate;

public record EligibilityResponse(
        Long donorId,
        boolean eligible,
        String reason,
        LocalDate nextEligibleDate) {}