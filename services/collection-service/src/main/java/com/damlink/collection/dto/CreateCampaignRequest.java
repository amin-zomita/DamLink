package com.damlink.collection.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record CreateCampaignRequest(
        @NotBlank(message = "Le titre de la campagne est obligatoire")
        String title,
        String description,
        @NotNull(message = "La date de début est obligatoire")
        LocalDate startDate,
        @NotNull(message = "La date de fin est obligatoire")
        LocalDate endDate
) {
}