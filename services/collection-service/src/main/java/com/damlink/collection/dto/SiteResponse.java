package com.damlink.collection.dto;

public record SiteResponse(
        Long id,
        String name,
        String address,
        String city,
        Double latitude,
        Double longitude,
        Long campaignId,
        boolean active
) {
}