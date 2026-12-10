package com.damlink.stock.domain;

/** Statut d'une unité ; transitions : UnitStatusPolicy (contrat §1.2). */
public enum UnitStatus {
    AVAILABLE, RESERVED, DELIVERED, TRANSFUSED, QUARANTINED, EXPIRED, DESTROYED
}
