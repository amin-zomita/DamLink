package com.damlink.geo.controller;

import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.dto.NearbyDonorResponse;
import com.damlink.geo.service.NearbyDonorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import org.springframework.security.access.prepost.PreAuthorize;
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
@Tag(name = "Donneurs à proximité", description = "Recherche des donneurs éligibles et compatibles autour d'un point")
public class NearbyDonorController {

    private final NearbyDonorService nearbyDonorService;

    public NearbyDonorController(NearbyDonorService nearbyDonorService) {
        this.nearbyDonorService = nearbyDonorService;
    }

    @PreAuthorize("hasAnyRole('STOCK_MANAGER','ADMIN','COLLECTION_AGENT')")
    @GetMapping("/nearby")
    @Operation(summary = "Donneurs compatibles à proximité",
            description = "Donneurs éligibles dont le groupe est compatible avec le groupe recherché, dans le rayon, "
                    + "triés par distance (au plus max-recipients). Rôles : STOCK_MANAGER, COLLECTION_AGENT, ADMIN.")
    @ApiResponse(responseCode = "200", description = "Liste triée par distance croissante (éventuellement vide)")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR : paramètre manquant, hors bornes ou groupe inconnu")
    @ApiResponse(responseCode = "401", description = "Jeton absent, expiré ou invalide")
    @ApiResponse(responseCode = "403", description = "Rôle non autorisé")
    public List<NearbyDonorResponse> nearby(
            @Parameter(description = "Latitude WGS84, -90..90") @RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
            @Parameter(description = "Longitude WGS84, -180..180") @RequestParam @DecimalMin("-180") @DecimalMax("180") double lon,
            @Parameter(description = "Rayon en km, 0 < r <= max-radius-km (défaut default-radius-km)")
            @RequestParam(required = false) @DecimalMin(value = "0", inclusive = false) Double radiusKm,
            @Parameter(description = "Groupe recherché ; la réponse contient les groupes compatibles")
            @RequestParam BloodGroup bloodGroup) {
        return nearbyDonorService.searchNearby(lat, lon, radiusKm, bloodGroup);
    }
}
