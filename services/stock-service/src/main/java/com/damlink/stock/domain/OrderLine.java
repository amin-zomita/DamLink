package com.damlink.stock.domain;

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
 * Unité affectée à une commande (contrat §2). L'unicité de unit_id est la seconde barrière contre
 * la double réservation ; supprimée à la libération, gardée à la délivrance.
 */
@Entity
@Table(name = "order_line", uniqueConstraints = @UniqueConstraint(name = OrderLine.UNIQUE_UNIT, columnNames = "unit_id"))
@Getter
@Setter
@NoArgsConstructor
public class OrderLine {

    /** Nom de la contrainte, reconnu par GlobalExceptionHandler (409 UNIT_ALREADY_RESERVED). */
    public static final String UNIQUE_UNIT = "uk_order_line_unit";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private HospitalOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false)
    private BloodUnit unit;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    public OrderLine(HospitalOrder order, BloodUnit unit, Instant assignedAt) {
        this.order = order;
        this.unit = unit;
        this.assignedAt = assignedAt;
    }
}
