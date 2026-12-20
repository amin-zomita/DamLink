package com.damlink.geo.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Alerte d'urgence créée sur stock.level.critical (contrat §2 et §7.1). Une seule alerte OPEN par
 * (centre, groupe) : index unique partiel ux_alert_open_center_group (db/geo-indexes.sql).
 * Position du centre en deux colonnes (plan B, pas de type spatial).
 */
@Entity
@Table(name = "emergency_alerts")
@Getter
@Setter
@NoArgsConstructor
public class EmergencyAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "center_id", nullable = false)
    private Long centerId;

    @Column(name = "center_name", nullable = false, length = 200)
    private String centerName;

    @Column(name = "center_latitude", nullable = false)
    private double centerLatitude;

    @Column(name = "center_longitude", nullable = false)
    private double centerLongitude;

    /** Groupe recherché (celui en pénurie). */
    @Enumerated(EnumType.STRING)
    @Column(name = "blood_group", nullable = false, length = 10)
    private BloodGroup bloodGroup;

    /** Liste figée à la création (ligne §2.1), stockée en texte. */
    @Convert(converter = BloodGroupListConverter.class)
    @Column(name = "compatible_groups", nullable = false, length = 100)
    private List<BloodGroup> compatibleGroups = new ArrayList<>();

    @Column(name = "radius_km", nullable = false)
    private double radiusKm;

    @Column(name = "available_units", nullable = false)
    private int availableUnits;

    @Column(nullable = false)
    private int threshold;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AlertStatus status;

    /** eventId du stock.level.critical à l'origine de l'alerte (traçabilité). */
    @Column(name = "source_event_id", nullable = false, unique = true)
    private UUID sourceEventId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_reason", length = 500)
    private String closedReason;

    /** Verrou optimiste : deux clôtures concurrentes → 409 CONCURRENT_UPDATE. */
    @Version
    private Long version;

    /** Destinataires (relation interne au service), triés par distance croissante. */
    @OneToMany(mappedBy = "alert", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("distanceKm ASC, donorId ASC")
    private List<AlertRecipient> recipients = new ArrayList<>();

    public void addRecipient(AlertRecipient recipient) {
        recipient.setAlert(this);
        recipients.add(recipient);
    }
}
