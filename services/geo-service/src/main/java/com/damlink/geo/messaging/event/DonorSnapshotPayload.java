package com.damlink.geo.messaging.event;

import com.damlink.geo.domain.BloodGroup;

import java.time.Instant;
import java.time.LocalDate;

/**
 * État courant d'un donneur, même payload pour donor.registered, donor.updated et
 * donor.eligibility.changed (proposition MS7, events.md §4.1 et §4.2, contrat §7.2).
 */
public record DonorSnapshotPayload(Long donorId, String keycloakUsername, BloodGroup bloodGroup,
                                   Double latitude, Double longitude, Boolean eligible,
                                   LocalDate nextEligibleDate, Instant occurredAt) {
}
