package com.damlink.geo.dto;

import com.damlink.geo.domain.BloodGroup;

import java.time.LocalDate;

public record NearbyDonorResponse(Long donorId, String keycloakUsername, BloodGroup bloodGroup,
                                  double distanceKm, LocalDate nextEligibleDate) {
}
