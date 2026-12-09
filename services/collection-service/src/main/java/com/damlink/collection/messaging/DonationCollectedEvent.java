package com.damlink.collection.messaging;

import com.damlink.collection.enums.BloodGroup;

import java.time.Instant;
import java.util.UUID;

public record DonationCollectedEvent(
        UUID eventId,
        String eventType,
        Instant occurredAt,
        Long donationId,
        String bagCode,
        Long appointmentId,
        Long donorId,
        Long siteId,
        Long campaignId,
        BloodGroup bloodGroup,
        Integer volumeMl
) {
}