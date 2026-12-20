package com.damlink.collection.messaging;

import com.damlink.collection.enums.BloodGroup;

import java.time.Instant;

/** Données métier de donation.collected consommées notamment par lab-service (MS3). */
public record DonationCollectedPayload(
        Long donationId,
        String bagCode,
        Long donorId,
        BloodGroup bloodGroup,
        Instant collectedAt
) {
}
