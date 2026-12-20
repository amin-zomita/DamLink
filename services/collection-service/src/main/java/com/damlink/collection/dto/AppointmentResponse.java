package com.damlink.collection.dto;

import com.damlink.collection.enums.AppointmentStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record AppointmentResponse(
        Long id,
        Long donorId,
        Long slotId,
        Long siteId,
        String siteName,
        LocalDate slotDate,
        LocalTime startTime,
        LocalTime endTime,
        AppointmentStatus status,
        String statusReason,
        Instant createdAt,
        Instant updatedAt
) {
}