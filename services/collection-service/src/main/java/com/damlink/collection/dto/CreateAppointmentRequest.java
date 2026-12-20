package com.damlink.collection.dto;

import jakarta.validation.constraints.NotNull;

public record CreateAppointmentRequest(
        @NotNull(message = "L'identifiant du créneau est obligatoire")
        Long slotId
) {
}