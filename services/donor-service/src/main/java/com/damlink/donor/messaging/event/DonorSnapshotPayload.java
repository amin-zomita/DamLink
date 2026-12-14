package com.damlink.donor.messaging.event;

import com.damlink.donor.domain.BloodGroup;

import java.time.Instant;
import java.time.LocalDate;

/**
 * État complet d'un donneur : même payload pour donor.registered, donor.updated et
 * donor.eligibility.changed (docs/contracts/events.md §4.1 et §4.2).
 */
public record DonorSnapshotPayload(Long donorId, String keycloakUsername, BloodGroup bloodGroup,
                                   Double latitude, Double longitude, Boolean eligible,
                                   LocalDate nextEligibleDate, Instant occurredAt) {
}
