package com.damlink.stock.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Unité (poche) de produit sanguin qualifiée (contrat §2). Le code est le bagCode de MS2/MS3 ;
 * donationId et deliveredToHospitalId sont des références par identifiant, sans jointure.
 * Le statut ne change que par MovementRecorder (journal + contrôle de l'automate).
 */
@Entity
@Table(name = "blood_unit",
        uniqueConstraints = @UniqueConstraint(name = "uk_blood_unit_code", columnNames = "code"),
        indexes = {
                @Index(name = "idx_unit_fefo", columnList = "status, blood_group, product_type, expiry_date"),
                @Index(name = "idx_unit_level", columnList = "center_id, blood_group, status")})
@Getter
@Setter
@NoArgsConstructor
public class BloodUnit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** DL-AAAA-NNNNNN. */
    @Column(nullable = false, length = 20)
    private String code;

    @Column(name = "donation_id", nullable = false)
    private Long donationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "blood_group", nullable = false, length = 10)
    private BloodGroup bloodGroup;

    @Enumerated(EnumType.STRING)
    @Column(name = "product_type", nullable = false, length = 20)
    private ProductType productType;

    @Column(name = "collected_at", nullable = false)
    private Instant collectedAt;

    @Column(name = "qualified_at", nullable = false)
    private Instant qualifiedAt;

    /** Périmée si expiryDate &lt; aujourd'hui (fuseau Africa/Tunis, voir StockClock). */
    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UnitStatus status;

    /** Interne au service. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "center_id", nullable = false)
    private StorageCenter center;

    /** Référence MS5, renseignée à la délivrance ; sert au contrôle d'accès HOSPITAL. */
    @Column(name = "delivered_to_hospital_id")
    private Long deliveredToHospitalId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Première barrière contre la double réservation (verrou optimiste). */
    @Version
    private Long version;
}
