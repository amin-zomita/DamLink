package com.damlink.lab.messaging.event;

import com.damlink.lab.domain.BloodGroup;

import java.time.Instant;

/** Payload défini par MS2 ; MS3 ne lit que les champs utiles (siteId et campaignId sont ignorés). */
public record DonationCollectedPayload(Long donationId, String bagCode, Long donorId,
                                       BloodGroup bloodGroup, Instant collectedAt) {
}
