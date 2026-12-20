package com.damlink.collection.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;
import java.time.LocalTime;

public record CreateSlotRequest(
        @NotNull(message = "L'identifiant du site est obligatoire")
        Long siteId,
        Long campaignId,
        @NotNull(message = "La date du créneau est obligatoire")
        LocalDate slotDate,
        @NotNull(message = "L'heure de début est obligatoire")
        LocalTime startTime,
        @NotNull(message = "L'heure de fin est obligatoire")
        LocalTime endTime,
        @NotNull(message = "La capacité est obligatoire")
        @Positive(message = "La capacité doit être supérieure à 0")
        Integer capacity
) {
}