package com.damlink.geo.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Copie locale de la position et de l'éligibilité d'un donneur de MS1 (contrat §2), alimentée
 * uniquement par les événements donor.*. Plan B (pas de PostGIS) : position en deux colonnes
 * latitude / longitude ; les deux nulles = pas de position connue, le donneur n'apparaît dans
 * aucune recherche. Index GiST sur ll_to_earth(latitude, longitude) : db/geo-indexes.sql.
 */
@Entity
@Table(name = "donor_locations")
@Getter
@Setter
@NoArgsConstructor
public class DonorLocation {

    /** Identifiant du donneur dans MS1 : non généré. */
    @Id
    @Column(name = "donor_id")
    private Long donorId;

    @Column(name = "keycloak_username", unique = true, length = 100)
    private String keycloakUsername;

    @Enumerated(EnumType.STRING)
    @Column(name = "blood_group", nullable = false, length = 10)
    private BloodGroup bloodGroup;

    /** Degrés décimaux WGS84 ; null si le donneur n'a pas de position. */
    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    @Column(nullable = false)
    private boolean eligible;

    @Column(name = "next_eligible_date")
    private LocalDate nextEligibleDate;

    /** occurredAt du dernier événement appliqué (protection contre le désordre). */
    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public DonorLocation(Long donorId) {
        this.donorId = donorId;
    }
}
