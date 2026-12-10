package com.damlink.geo.controller;

import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.dto.NearbyDonorResponse;
import com.damlink.geo.service.NearbyDonorService;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Recherche des donneurs éligibles et compatibles autour d'un point (contrat §4, règle §2.2).
 * Bornes de lat, lon et radiusKm > 0 vérifiées ici ; radiusKm ≤ max-radius-km dans le service
 * (borne de configuration). Toutes → 400 VALIDATION_ERROR.
 */
@RestController
@RequestMapping("/api/v1/geo/donors")
public class NearbyDonorController {

    private final NearbyDonorService nearbyDonorService;

    public NearbyDonorController(NearbyDonorService nearbyDonorService) {
        this.nearbyDonorService = nearbyDonorService;
    }

    @GetMapping("/nearby")
    public List<NearbyDonorResponse> nearby(
            @RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
            @RequestParam @DecimalMin("-180") @DecimalMax("180") double lon,
            @RequestParam(required = false) @DecimalMin(value = "0", inclusive = false) Double radiusKm,
            @RequestParam BloodGroup bloodGroup) {
        return nearbyDonorService.searchNearby(lat, lon, radiusKm, bloodGroup);
    }
}
