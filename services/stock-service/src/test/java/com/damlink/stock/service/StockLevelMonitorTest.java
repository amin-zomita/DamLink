package com.damlink.stock.service;

import com.damlink.stock.config.StockProperties;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.StockLevelAlertState;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.StockLevelAlertStateRepository;
import com.damlink.stock.repository.StorageCenterRepository;
import com.damlink.stock.support.Fixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Seuil critique (contrat §6) : une seule notification par franchissement, réarmement, état initial muet. */
@ExtendWith(MockitoExtension.class)
class StockLevelMonitorTest {

    @Mock
    private BloodUnitRepository unitRepository;
    @Mock
    private StockLevelAlertStateRepository alertStateRepository;
    @Mock
    private StorageCenterRepository centerRepository;
    @Mock
    private StockLevelNotifier notifier;

    private final StorageCenter center = Fixtures.center(1);
    private final StockLevelAlertState state = new StockLevelAlertState(1L, BloodGroup.O_NEG);
    private StockLevelMonitor monitor;

    @BeforeEach
    void setUp() {
        monitor = new StockLevelMonitor(unitRepository, alertStateRepository, centerRepository, notifier,
                new StockProperties(), new StockClock(Fixtures.clock()));
        lenient().when(alertStateRepository.findByCenterIdAndBloodGroup(1L, BloodGroup.O_NEG)).thenReturn(Optional.of(state));
    }

    @Test
    void crossingBelowThreshold_notifiesOnceWithContractPayload() {
        when(unitRepository.countAvailable(1L, BloodGroup.O_NEG, Fixtures.TODAY)).thenReturn(11L, 9L, 8L);

        monitor.check(center, BloodGroup.O_NEG);   // 11 >= 10 : rien
        monitor.check(center, BloodGroup.O_NEG);   // 9 < 10 : notification
        monitor.check(center, BloodGroup.O_NEG);   // 8 : déjà sous le seuil, pas de doublon

        ArgumentCaptor<StockLevelCriticalInfo> info = ArgumentCaptor.forClass(StockLevelCriticalInfo.class);
        verify(notifier, times(1)).onCriticalLevel(info.capture());
        assertThat(info.getValue()).isEqualTo(new StockLevelCriticalInfo(1L, "CNTS Tunis", 36.8065, 10.1815,
                BloodGroup.O_NEG, 9, 10, Fixtures.NOW));
        assertThat(state.isBelowThreshold()).isTrue();
        assertThat(state.getLastNotifiedAt()).isEqualTo(Fixtures.NOW);
    }

    @Test
    void levelBackAtThreshold_rearmsWithoutNotification_thenNotifiesAgainOnNextCrossing() {
        state.setBelowThreshold(true);
        when(unitRepository.countAvailable(1L, BloodGroup.O_NEG, Fixtures.TODAY)).thenReturn(10L, 9L);

        monitor.check(center, BloodGroup.O_NEG);   // 10 >= 10 : réarmement
        assertThat(state.isBelowThreshold()).isFalse();
        verify(notifier, never()).onCriticalLevel(any());

        monitor.check(center, BloodGroup.O_NEG);   // 9 : nouveau franchissement
        verify(notifier, times(1)).onCriticalLevel(any());
    }

    @Test
    void levelAboveThreshold_neverNotifies() {
        when(unitRepository.countAvailable(1L, BloodGroup.O_NEG, Fixtures.TODAY)).thenReturn(15L);

        monitor.check(center, BloodGroup.O_NEG);

        verify(notifier, never()).onCriticalLevel(any());
        assertThat(state.isBelowThreshold()).isFalse();
    }

    @Test
    void initialize_recordsStateOfEveryActiveCenterAndGroup_withoutNotification() {
        when(centerRepository.findByActiveTrueOrderByIdAsc()).thenReturn(List.of(center));
        when(alertStateRepository.findByCenterIdAndBloodGroup(eq(1L), any())).thenReturn(Optional.empty());
        when(unitRepository.countAvailable(eq(1L), any(), eq(Fixtures.TODAY))).thenReturn(0L);
        when(unitRepository.countAvailable(1L, BloodGroup.O_NEG, Fixtures.TODAY)).thenReturn(11L);
        List<StockLevelAlertState> saved = new ArrayList<>();
        when(alertStateRepository.save(any())).thenAnswer(inv -> {
            saved.add(inv.getArgument(0));
            return inv.getArgument(0);
        });

        monitor.initialize();

        assertThat(saved).hasSize(8);
        assertThat(saved).filteredOn(StockLevelAlertState::isBelowThreshold).hasSize(7);
        assertThat(saved).filteredOn(s -> s.getBloodGroup() == BloodGroup.O_NEG)
                .singleElement().extracting(StockLevelAlertState::isBelowThreshold).isEqualTo(false);
        verify(notifier, never()).onCriticalLevel(any());
    }

    @Test
    void check_byUnknownCenterId_doesNothing() {
        when(centerRepository.findById(anyLong())).thenReturn(Optional.empty());

        monitor.check(99L, BloodGroup.O_NEG);

        verify(unitRepository, never()).countAvailable(anyLong(), any(), any());
        verify(notifier, never()).onCriticalLevel(any());
    }
}
