package com.damlink.geo.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Donneur destinataire d'une alerte (contrat §2) : photographie au moment de l'alerte, sans
 * recalcul. Sert /geo/alerts/me par keycloakUsername.
 */
@Entity
@Table(name = "alert_recipients",
        uniqueConstraints = @UniqueConstraint(name = "ux_recipient_alert_donor", columnNames = {"alert_id", "donor_id"}))
@Getter
@Setter
@NoArgsConstructor
public class AlertRecipient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Relation interne au service (autorisée) : l'alerte et ses destinataires vivent dans la même base. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "alert_id", nullable = false)
    private EmergencyAlert alert;

    @Column(name = "donor_id", nullable = false)
    private Long donorId;

    @Column(name = "keycloak_username", length = 100)
    private String keycloakUsername;

    /** Arrondie à 0,01 km. */
    @Column(name = "distance_km", nullable = false)
    private double distanceKm;

    @Column(name = "notified_at", nullable = false)
    private Instant notifiedAt;

    public AlertRecipient(Long donorId, String keycloakUsername, double distanceKm, Instant notifiedAt) {
        this.donorId = donorId;
        this.keycloakUsername = keycloakUsername;
        this.distanceKm = distanceKm;
        this.notifiedAt = notifiedAt;
    }
}
