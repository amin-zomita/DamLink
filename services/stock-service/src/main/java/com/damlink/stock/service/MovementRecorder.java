package com.damlink.stock.service;

import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.StockMovement;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.repository.StockMovementRepository;
import com.damlink.stock.security.CurrentUser;
import org.springframework.stereotype.Component;

/**
 * Seul point de changement du statut d'une unité : contrôle l'automate (UnitStatusPolicy),
 * met à jour l'unité et écrit un StockMovement, dans la transaction de l'appelant (propagation
 * par défaut). Acteur = sub de l'utilisateur connecté, ou "system" hors requête.
 */
@Component
public class MovementRecorder {

    private final StockMovementRepository movementRepository;
    private final UnitStatusPolicy unitStatusPolicy;
    private final CurrentUser currentUser;
    private final StockClock stockClock;

    public MovementRecorder(StockMovementRepository movementRepository, UnitStatusPolicy unitStatusPolicy,
                            CurrentUser currentUser, StockClock stockClock) {
        this.movementRepository = movementRepository;
        this.unitStatusPolicy = unitStatusPolicy;
        this.currentUser = currentUser;
        this.stockClock = stockClock;
    }

    /** Entrée en stock (ENTRY, fromStatus nul) d'une unité déjà enregistrée. */
    public StockMovement recordEntry(BloodUnit unit, String actor) {
        return save(unit, MovementType.ENTRY, null, unit.getStatus(), null, null, actor);
    }

    /** Transition avec l'acteur courant (sub ou "system"). */
    public StockMovement transition(BloodUnit unit, UnitStatus to, Long orderId, String reason) {
        return transition(unit, to, orderId, reason, currentUser.actor());
    }

    /** Transition avec un acteur explicite ("system", "event:bag.qualified"...). */
    public StockMovement transition(BloodUnit unit, UnitStatus to, Long orderId, String reason, String actor) {
        UnitStatus from = unit.getStatus();
        MovementType type = unitStatusPolicy.movementFor(from, to);
        unit.setStatus(to);
        unit.setUpdatedAt(stockClock.now());
        return save(unit, type, from, to, orderId, reason, actor);
    }

    private StockMovement save(BloodUnit unit, MovementType type, UnitStatus from, UnitStatus to, Long orderId,
                               String reason, String actor) {
        StockMovement movement = new StockMovement();
        movement.setUnitId(unit.getId());
        movement.setUnitCode(unit.getCode());
        movement.setType(type);
        movement.setFromStatus(from);
        movement.setToStatus(to);
        movement.setOrderId(orderId);
        movement.setReason(reason);
        movement.setActor(actor);
        movement.setOccurredAt(stockClock.now());
        return movementRepository.save(movement);
    }
}
