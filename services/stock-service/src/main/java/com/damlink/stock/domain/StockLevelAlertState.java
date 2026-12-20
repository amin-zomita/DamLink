package com.damlink.stock.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Anti-doublon de l'alerte de stock critique (contrat §6) : une ligne par (centre, groupe).
 * belowThreshold = true : alerte déjà émise, ou état initial sous le seuil.
 */
@Entity
@Table(name = "stock_level_alert_state",
        uniqueConstraints = @UniqueConstraint(name = "uk_alert_state_center_group", columnNames = {"center_id", "blood_group"}))
@Getter
@Setter
@NoArgsConstructor
public class StockLevelAlertState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "center_id", nullable = false)
    private Long centerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "blood_group", nullable = false, length = 10)
    private BloodGroup bloodGroup;

    @Column(name = "below_threshold", nullable = false)
    private boolean belowThreshold;

    /** Nul si jamais publié. */
    @Column(name = "last_notified_at")
    private Instant lastNotifiedAt;

    public StockLevelAlertState(Long centerId, BloodGroup bloodGroup) {
        this.centerId = centerId;
        this.bloodGroup = bloodGroup;
    }
}
