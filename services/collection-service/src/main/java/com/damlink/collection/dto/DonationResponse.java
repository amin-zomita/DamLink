package com.damlink.collection.dto;

import com.damlink.collection.enums.BloodGroup;

import java.time.Instant;

public record DonationResponse(
        Long id,
        String bagCode,
        Long appointmentId,
        Long donorId,
        Long siteId,
        Long campaignId,
        BloodGroup bloodGroup,
        Integer volumeMl,
        Instant collectedAt
) {
}