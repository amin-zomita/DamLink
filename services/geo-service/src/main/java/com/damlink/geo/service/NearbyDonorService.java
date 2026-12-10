package com.damlink.geo.service;

import com.damlink.geo.config.GeoProperties;
import com.damlink.geo.domain.BloodCompatibility;
import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.dto.NearbyDonorResponse;
import com.damlink.geo.exception.InvalidRequestParameterException;
import com.damlink.geo.mapper.NearbyDonorMapper;
import com.damlink.geo.repository.DonorLocationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Recherche des donneurs éligibles et compatibles autour d'un point (règle §2.2). Sert
 * GET /geo/donors/nearby et la création d'une alerte.
 */
@Service
public class NearbyDonorService {

    private final DonorLocationRepository donorLocations;
    private final GeoProperties properties;
    private final Clock clock;

    public NearbyDonorService(DonorLocationRepository donorLocations, GeoProperties properties, Clock clock) {
        this.donorLocations = donorLocations;
        this.properties = properties;
        this.clock = clock;
    }

    /** GET /geo/donors/nearby : radiusKm null → default-radius-km ; > max-radius-km → 400 VALIDATION_ERROR. */
    @Transactional(readOnly = true)
    public List<NearbyDonorResponse> searchNearby(double lat, double lon, Double radiusKm, BloodGroup needed) {
        double radius = radiusKm == null ? properties.defaultRadiusKm() : radiusKm;
        if (radius > properties.maxRadiusKm()) {
            throw new InvalidRequestParameterException("radiusKm",
                    "doit etre inferieur ou egal a " + properties.maxRadiusKm() + " km");
        }
        return findCompatibleDonors(lat, lon, radius, needed);
    }

    /** Règle §2.2 : éligibles, compatibles (§2.1), dans le rayon, triés par distance, au plus max-recipients. */
    @Transactional(readOnly = true)
    public List<NearbyDonorResponse> findCompatibleDonors(double lat, double lon, double radiusKm, BloodGroup needed) {
        List<String> groups = BloodCompatibility.compatibleDonorsFor(needed).stream().map(Enum::name).toList();
        LocalDate today = LocalDate.now(clock);
        return donorLocations.findNearby(lat, lon, radiusKm * 1000.0, groups, today, properties.maxRecipients())
                .stream()
                .map(NearbyDonorMapper::toResponse)
                .toList();
    }
}
