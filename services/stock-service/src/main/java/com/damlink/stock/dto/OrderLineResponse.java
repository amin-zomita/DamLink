package com.damlink.stock.dto;

import java.time.LocalDate;

/** Unité affectée à une commande. */
public record OrderLineResponse(String unitCode, LocalDate expiryDate) {
}
