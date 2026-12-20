package com.damlink.stock.domain;

/** Type de mouvement du journal stock_movement (contrat §2). */
public enum MovementType {
    ENTRY, RESERVATION, RELEASE, DELIVERY, TRANSFUSION, QUARANTINE, QUARANTINE_LIFTED, EXPIRY, DESTRUCTION
}
