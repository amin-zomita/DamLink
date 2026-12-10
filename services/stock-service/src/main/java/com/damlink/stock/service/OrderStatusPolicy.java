package com.damlink.stock.service;

import com.damlink.stock.domain.OrderStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

import static com.damlink.stock.domain.OrderStatus.CANCELLED;
import static com.damlink.stock.domain.OrderStatus.DELIVERED;
import static com.damlink.stock.domain.OrderStatus.PENDING;
import static com.damlink.stock.domain.OrderStatus.REJECTED;
import static com.damlink.stock.domain.OrderStatus.RESERVED;

/**
 * Automate des commandes (contrat §1.3) : qui peut faire la transition et si le motif est
 * obligatoire. DELIVERED, REJECTED et CANCELLED sont terminaux ; toute autre transition (y compris
 * vers le statut courant) -> 409 INVALID_STATUS_TRANSITION.
 */
@Component
public class OrderStatusPolicy {

    /** Acteur autorisé pour une transition. */
    public enum Actor { STOCK_MANAGER, HOSPITAL_OWNER }

    /** Règle d'une transition autorisée. */
    public record Rule(Actor actor, boolean reasonRequired) {
    }

    private static final Map<OrderStatus, Map<OrderStatus, Rule>> MATRIX = new EnumMap<>(OrderStatus.class);

    static {
        allow(PENDING, RESERVED, Actor.STOCK_MANAGER, false);
        allow(RESERVED, DELIVERED, Actor.STOCK_MANAGER, false);
        allow(RESERVED, PENDING, Actor.STOCK_MANAGER, true);
        allow(PENDING, REJECTED, Actor.STOCK_MANAGER, true);
        allow(RESERVED, REJECTED, Actor.STOCK_MANAGER, true);
        allow(PENDING, CANCELLED, Actor.HOSPITAL_OWNER, false);
        allow(RESERVED, CANCELLED, Actor.HOSPITAL_OWNER, false);
    }

    private static void allow(OrderStatus from, OrderStatus to, Actor actor, boolean reasonRequired) {
        MATRIX.computeIfAbsent(from, k -> new EnumMap<>(OrderStatus.class)).put(to, new Rule(actor, reasonRequired));
    }

    /** Règle de la transition, ou 409 INVALID_STATUS_TRANSITION si elle n'existe pas. */
    public Rule ruleFor(OrderStatus from, OrderStatus to) {
        Rule rule = MATRIX.getOrDefault(from, Map.of()).get(to);
        if (rule == null) {
            throw UnitStatusPolicy.invalid(from, to);
        }
        return rule;
    }
}
