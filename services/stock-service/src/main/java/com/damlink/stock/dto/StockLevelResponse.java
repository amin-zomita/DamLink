package com.damlink.stock.dto;

import com.damlink.stock.domain.BloodGroup;

/** Niveau de stock d'un groupe dans un centre ; critical = available &lt; threshold (contrat §3). */
public record StockLevelResponse(Long centerId, String centerCode, BloodGroup bloodGroup,
                                 int available, int threshold, boolean critical) {
}
