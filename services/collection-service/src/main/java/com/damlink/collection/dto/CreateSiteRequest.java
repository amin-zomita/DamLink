package com.damlink.collection.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateSiteRequest(
        @NotBlank(message = "Le nom du site est obligatoire")
        String name,
        @NotBlank(message = "L'adresse est obligatoire")
        String address,
        @NotBlank(message = "La ville est obligatoire")
        String city,
        Double latitude,
        Double longitude,
        Long campaignId
) {
}