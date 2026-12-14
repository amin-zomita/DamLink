package com.damlink.donor.messaging.event;

import com.damlink.donor.domain.BloodGroup;

import java.time.Instant;

/** Payload de donation.collected, défini par MS2 (docs/contracts/events.md §4.3). */
public record DonationCollectedPayload(Long donationId, String bagCode, Long donorId,
                                       BloodGroup bloodGroup, Instant collectedAt) {
}
