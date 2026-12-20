package com.damlink.stock.service;

import com.damlink.stock.exception.InvalidRequestException;
import org.springframework.data.domain.Sort;

import java.util.List;

/**
 * Listes blanches des propriétés triables, contrôlées avant la requête : champs scalaires de la réponse
 * portés par l'entité sous le même nom. Toute autre propriété : 400 VALIDATION_ERROR sur le champ sort.
 * L'option ignorecase est refusée aussi : lower() échoue sur une colonne non textuelle (500).
 */
final class SortPolicy {

    static final List<String> UNIT_PROPERTIES = List.of("id", "code", "donationId", "bloodGroup", "productType",
            "collectedAt", "qualifiedAt", "expiryDate", "status", "deliveredToHospitalId", "updatedAt");

    static final List<String> ORDER_PROPERTIES = List.of("id", "hospitalId", "centerId", "bloodGroup", "productType",
            "quantity", "urgency", "status", "statusReason", "note", "createdAt", "reservedAt", "deliveredAt", "updatedAt");

    private SortPolicy() {
    }

    static void check(Sort sort, List<String> allowed) {
        for (Sort.Order order : sort) {
            if (!allowed.contains(order.getProperty())) {
                throw new InvalidRequestException("sort", "tri non pris en charge : " + order.getProperty()
                        + " (propriétés admises : " + String.join(", ", allowed) + ")");
            }
            if (order.isIgnoreCase()) {
                throw new InvalidRequestException("sort", "option ignorecase non prise en charge");
            }
        }
    }
}
