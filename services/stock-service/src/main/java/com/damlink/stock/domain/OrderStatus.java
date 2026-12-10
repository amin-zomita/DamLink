package com.damlink.stock.domain;

/** Statut d'une commande ; transitions : OrderStatusPolicy (contrat §1.3). */
public enum OrderStatus {
    PENDING, RESERVED, DELIVERED, REJECTED, CANCELLED
}
