package com.damlink.geo.dto;

import java.time.Instant;

public record RecipientResponse(Long donorId, String keycloakUsername, double distanceKm, Instant notifiedAt) {
}
