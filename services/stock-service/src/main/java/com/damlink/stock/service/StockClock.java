package com.damlink.stock.service;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Dates du service, toutes tirées du bean Clock (UTC). La péremption est une date civile locale :
 * « aujourd'hui » est la date du jour dans le fuseau Africa/Tunis (contrat §1.1).
 */
@Component
public class StockClock {

    public static final ZoneId ZONE = ZoneId.of("Africa/Tunis");

    private final Clock clock;

    public StockClock(Clock clock) {
        this.clock = clock;
    }

    public Instant now() {
        return clock.instant();
    }

    public LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZONE);
    }

    /** Périmée si expiryDate &lt; aujourd'hui. */
    public boolean isExpired(LocalDate expiryDate) {
        return expiryDate.isBefore(today());
    }

    /** Date civile (Africa/Tunis) d'un instant, pour le calcul de la péremption par défaut. */
    public static LocalDate localDate(Instant instant) {
        return LocalDate.ofInstant(instant, ZONE);
    }
}
