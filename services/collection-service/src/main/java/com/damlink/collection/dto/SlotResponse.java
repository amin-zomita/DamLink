package com.damlink.collection.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public record SlotResponse(
        Long id,
        Long siteId,
        String siteName,
        Long campaignId,
        LocalDate slotDate,
        LocalTime startTime,
        LocalTime endTime,
        Integer capacity,
        Integer bookedCount,
        Integer remainingCapacity
) {
}