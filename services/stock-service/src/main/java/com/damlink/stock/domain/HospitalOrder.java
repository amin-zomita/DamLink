package com.damlink.stock.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Commande d'un hôpital (contrat §2). hospitalId vient du claim hospital_id et createdBy du claim
 * sub, jamais du corps de la requête. centerId est un identifiant interne sans @ManyToOne.
 */
@Entity
@Table(name = "hospital_order", indexes = {
        @Index(name = "idx_order_hospital", columnList = "hospital_id, status"),
        @Index(name = "idx_order_created", columnList = "created_at")})
@Getter
@Setter
@NoArgsConstructor
public class HospitalOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "hospital_id", nullable = false)
    private Long hospitalId;

    @Column(name = "created_by", nullable = false, length = 64)
    private String createdBy;

    @Column(name = "center_id", nullable = false)
    private Long centerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "blood_group", nullable = false, length = 10)
    private BloodGroup bloodGroup;

    @Enumerated(EnumType.STRING)
    @Column(name = "product_type", nullable = false, length = 20)
    private ProductType productType;

    /** 1..50 (validé à l'entrée). */
    @Column(nullable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Urgency urgency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    /** Motif de la dernière transition. */
    @Column(name = "status_reason", length = 500)
    private String statusReason;

    @Column(length = 500)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Remis à nul à la libération. */
    @Column(name = "reserved_at")
    private Instant reservedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Version
    private Long version;
}
