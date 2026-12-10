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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Journal des mouvements (contrat §2) : une ligne par changement de statut d'une unité,
 * jamais modifiée ni supprimée. Le code est recopié pour une lecture sans jointure.
 */
@Entity
@Table(name = "stock_movement", indexes = @Index(name = "idx_movement_unit_code", columnList = "unit_code, occurred_at"))
@Getter
@Setter
@NoArgsConstructor
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "unit_id", nullable = false)
    private Long unitId;

    @Column(name = "unit_code", nullable = false, length = 20)
    private String unitCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MovementType type;

    /** Nul pour ENTRY. */
    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20)
    private UnitStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20)
    private UnitStatus toStatus;

    @Column(name = "order_id")
    private Long orderId;

    @Column(length = 500)
    private String reason;

    /** sub de l'utilisateur, "system" (tâche, démarrage) ou "event:&lt;type&gt;" (consommateur). */
    @Column(nullable = false, length = 64)
    private String actor;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
}
