package com.damlink.stock.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** La péremption est une date civile à Tunis (contrat §1.1), pas une date UTC. */
class StockClockTest {

    @Test
    void today_usesAfricaTunisDate_notUtcDate() {
        StockClock clock = new StockClock(Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneOffset.UTC));

        assertThat(clock.today()).isEqualTo(LocalDate.of(2027, 1, 1));
    }

    @Test
    void isExpired_onlyWhenExpiryDateIsBeforeToday() {
        StockClock clock = new StockClock(Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC));

        assertThat(clock.isExpired(LocalDate.of(2026, 12, 9))).isTrue();
        assertThat(clock.isExpired(LocalDate.of(2026, 12, 10))).isFalse();
    }
}
