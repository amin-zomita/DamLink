package com.damlink.geo.repository;

import com.damlink.geo.domain.DonorLocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface DonorLocationRepository extends JpaRepository<DonorLocation, Long> {

    /**
     * Règle de recherche du contrat §2.2, plan B cube/earthdistance (PostgreSQL uniquement) :
     * <ol>
     *   <li>eligible = true ;</li>
     *   <li>next_eligible_date null ou ≤ :today ;</li>
     *   <li>position connue, dans la boîte englobante earth_box (sert l'index GiST
     *       ix_donor_locations_earth) puis à une distance earth_distance ≤ :radiusM (la boîte
     *       est un cube : le second filtre retire ses coins) ;</li>
     *   <li>groupe dans la liste des groupes compatibles.</li>
     * </ol>
     * Tri par distance croissante puis donor_id ; au plus :limit lignes.
     */
    @Query(value = """
            SELECT d.donor_id AS "donorId",
                   d.keycloak_username AS "keycloakUsername",
                   d.blood_group AS "bloodGroup",
                   d.next_eligible_date AS "nextEligibleDate",
                   earth_distance(ll_to_earth(:lat, :lon), ll_to_earth(d.latitude, d.longitude)) / 1000 AS "distanceKm"
            FROM donor_locations d
            WHERE d.latitude IS NOT NULL
              AND d.longitude IS NOT NULL
              AND d.eligible = true
              AND (d.next_eligible_date IS NULL OR d.next_eligible_date <= :today)
              AND d.blood_group IN (:groups)
              AND earth_box(ll_to_earth(:lat, :lon), :radiusM) @> ll_to_earth(d.latitude, d.longitude)
              AND earth_distance(ll_to_earth(:lat, :lon), ll_to_earth(d.latitude, d.longitude)) <= :radiusM
            ORDER BY "distanceKm", d.donor_id
            LIMIT :limit
            """, nativeQuery = true)
    List<NearbyDonorView> findNearby(@Param("lat") double lat,
                                     @Param("lon") double lon,
                                     @Param("radiusM") double radiusM,
                                     @Param("groups") Collection<String> groups,
                                     @Param("today") LocalDate today,
                                     @Param("limit") int limit);
}
