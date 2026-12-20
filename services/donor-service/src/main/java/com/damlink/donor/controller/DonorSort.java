package com.damlink.donor.controller;

import com.damlink.donor.exception.InvalidSortException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/** Propriétés triables de GET /donors : celles de DonorResponse, contrôlées avant la requête. */
final class DonorSort {

    private static final Set<String> ALLOWED = Set.of("id", "fullName", "email", "cin", "bloodGroup", "city",
            "latitude", "longitude", "lastDonationDate", "nextEligibleDate", "status");

    private DonorSort() {}

    /**
     * Refuse (400) toute propriété hors liste et l'option "ignorecase" : lower() échouerait sur un nombre
     * ou une date.
     */
    static Pageable checked(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (order.isIgnoreCase() || !ALLOWED.contains(order.getProperty())) {
                throw new InvalidSortException(order.getProperty());
            }
        }
        return pageable;
    }
}
