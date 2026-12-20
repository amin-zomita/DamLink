package com.damlink.stock.service;

import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.ErrorCodes;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static com.damlink.stock.domain.UnitStatus.AVAILABLE;
import static com.damlink.stock.domain.UnitStatus.DELIVERED;
import static com.damlink.stock.domain.UnitStatus.DESTROYED;
import static com.damlink.stock.domain.UnitStatus.EXPIRED;
import static com.damlink.stock.domain.UnitStatus.QUARANTINED;
import static com.damlink.stock.domain.UnitStatus.RESERVED;
import static com.damlink.stock.domain.UnitStatus.TRANSFUSED;

/**
 * Automate des unités (contrat §1.2) : chaque case autorisée donne le MovementType journalisé ;
 * toute case vide -> 409 INVALID_STATUS_TRANSITION. TRANSFUSED et DESTROYED sont terminaux.
 */
@Component
public class UnitStatusPolicy {

    /** Cibles admises par PATCH /units/{code}/status (AVAILABLE = levée de quarantaine). */
    public static final Set<UnitStatus> MANUAL_TARGETS = EnumSet.of(QUARANTINED, AVAILABLE, DESTROYED);

    private static final Map<UnitStatus, Map<UnitStatus, MovementType>> MATRIX = new EnumMap<>(UnitStatus.class);

    static {
        allow(AVAILABLE, RESERVED, MovementType.RESERVATION);
        allow(AVAILABLE, QUARANTINED, MovementType.QUARANTINE);
        allow(AVAILABLE, EXPIRED, MovementType.EXPIRY);
        allow(AVAILABLE, DESTROYED, MovementType.DESTRUCTION);
        allow(RESERVED, AVAILABLE, MovementType.RELEASE);
        allow(RESERVED, DELIVERED, MovementType.DELIVERY);
        allow(RESERVED, QUARANTINED, MovementType.QUARANTINE);
        allow(RESERVED, EXPIRED, MovementType.EXPIRY);
        allow(DELIVERED, TRANSFUSED, MovementType.TRANSFUSION);
        allow(QUARANTINED, AVAILABLE, MovementType.QUARANTINE_LIFTED);
        allow(QUARANTINED, RESERVED, MovementType.QUARANTINE_LIFTED);
        allow(QUARANTINED, DESTROYED, MovementType.DESTRUCTION);
        allow(EXPIRED, DESTROYED, MovementType.DESTRUCTION);
    }

    private static void allow(UnitStatus from, UnitStatus to, MovementType type) {
        MATRIX.computeIfAbsent(from, k -> new EnumMap<>(UnitStatus.class)).put(to, type);
    }

    public boolean isAllowed(UnitStatus from, UnitStatus to) {
        return MATRIX.getOrDefault(from, Map.of()).containsKey(to);
    }

    /** MovementType de la transition, ou 409 INVALID_STATUS_TRANSITION si la case est vide. */
    public MovementType movementFor(UnitStatus from, UnitStatus to) {
        MovementType type = MATRIX.getOrDefault(from, Map.of()).get(to);
        if (type == null) {
            throw invalid(from, to);
        }
        return type;
    }

    public static BusinessRuleException invalid(Object from, Object to) {
        return new BusinessRuleException(ErrorCodes.INVALID_STATUS_TRANSITION,
                "Transition interdite : " + from + " -> " + to);
    }
}
