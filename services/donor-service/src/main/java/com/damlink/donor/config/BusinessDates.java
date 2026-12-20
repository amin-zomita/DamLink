package com.damlink.donor.config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Dates métier de donor-service : toujours dans le fuseau de Tunis, quel que soit celui du poste. */
public final class BusinessDates {

    public static final ZoneId ZONE = ZoneId.of("Africa/Tunis");

    private BusinessDates() {
    }

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public static LocalDate dateOf(Instant instant) {
        return instant.atZone(ZONE).toLocalDate();
    }
}
