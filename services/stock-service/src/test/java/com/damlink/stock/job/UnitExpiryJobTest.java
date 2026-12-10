package com.damlink.stock.job;

import com.damlink.stock.service.StockClock;
import com.damlink.stock.service.UnitService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** La tâche passe la date du jour à Tunis au service, et survit à un échec d'accès aux données. */
@ExtendWith(MockitoExtension.class)
class UnitExpiryJobTest {

    @Mock
    private UnitService unitService;

    @Test
    void run_expiresWithTunisDate() {
        StockClock clock = new StockClock(Clock.fixed(Instant.parse("2026-12-10T23:30:00Z"), ZoneOffset.UTC));
        UnitExpiryJob realJob = new UnitExpiryJob(unitService, clock);
        when(unitService.expireOutdatedUnits(LocalDate.of(2026, 12, 11))).thenReturn(3);

        realJob.run();

        verify(unitService).expireOutdatedUnits(LocalDate.of(2026, 12, 11));
    }

    @Test
    void run_dataAccessFailure_isLoggedNotPropagated() {
        StockClock clock = new StockClock(Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC));
        UnitExpiryJob realJob = new UnitExpiryJob(unitService, clock);
        when(unitService.expireOutdatedUnits(LocalDate.of(2026, 12, 10))).thenThrow(new CannotAcquireLockException("verrou"));

        assertThatCode(realJob::run).doesNotThrowAnyException();
    }
}
