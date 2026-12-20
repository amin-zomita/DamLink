package com.damlink.geo.mapper;

import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.dto.NearbyDonorResponse;
import com.damlink.geo.repository.NearbyDonorView;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Ligne de recherche → DTO ; distance arrondie à 0,01 km (HALF_UP, contrat §2.2). */
public final class NearbyDonorMapper {

    private NearbyDonorMapper() {
    }

    public static NearbyDonorResponse toResponse(NearbyDonorView v) {
        return new NearbyDonorResponse(v.getDonorId(), v.getKeycloakUsername(), BloodGroup.valueOf(v.getBloodGroup()),
                roundKm(v.getDistanceKm()), v.getNextEligibleDate());
    }

    public static double roundKm(double km) {
        return BigDecimal.valueOf(km).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
