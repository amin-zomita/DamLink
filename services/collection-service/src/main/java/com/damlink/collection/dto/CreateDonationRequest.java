package com.damlink.collection.dto;

import com.damlink.collection.enums.BloodGroup;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateDonationRequest(
        @NotNull(message = "L'identifiant du rendez-vous est obligatoire")
        Long appointmentId,
        @NotNull(message = "Le groupe sanguin est obligatoire")
        BloodGroup bloodGroup,
        @NotNull(message = "Le volume prélevé est obligatoire")
        @Positive(message = "Le volume doit être supérieur à 0 ml")
        Integer volumeMl
) {
}