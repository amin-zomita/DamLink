package com.damlink.geo.domain;

/** Statut d'une alerte d'urgence : seule transition OPEN → CLOSED ; CLOSED est terminal (contrat §2). */
public enum AlertStatus {
    OPEN, CLOSED
}
