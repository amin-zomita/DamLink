package com.damlink.stock.repository;

import com.damlink.stock.domain.BloodGroup;

/** Ligne de l'agrégat « unités disponibles par centre et par groupe » (GET /units/summary). */
public record StockCount(Long centerId, BloodGroup bloodGroup, long available) {
}
