package com.damlink.collection.dto;

import com.damlink.collection.enums.CampaignStatus;

import java.time.Instant;
import java.time.LocalDate;

public record CampaignResponse(
        Long id,
        String title,
        String description,
        LocalDate startDate,
        LocalDate endDate,
        CampaignStatus status,
        Instant createdAt
) {
}