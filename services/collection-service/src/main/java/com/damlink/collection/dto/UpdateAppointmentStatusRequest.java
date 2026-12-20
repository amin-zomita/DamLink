package com.damlink.collection.dto;

import com.damlink.collection.enums.AppointmentStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateAppointmentStatusRequest(
        @NotNull(message = "Le nouveau statut est obligatoire")
        AppointmentStatus status,
        String statusReason
) {
}