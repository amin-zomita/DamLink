package com.damlink.stock.service;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.StockMovement;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.repository.StockMovementRepository;
import com.damlink.stock.security.CurrentUser;
import com.damlink.stock.support.Fixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Un StockMovement à chaque changement de statut ; acteur = sub ou « system ». */
@ExtendWith(MockitoExtension.class)
class MovementRecorderTest {

    @Mock
    private StockMovementRepository movementRepository;
    @Mock
    private CurrentUser currentUser;

    private MovementRecorder recorder;

    @BeforeEach
    void setUp() {
        recorder = new MovementRecorder(movementRepository, new UnitStatusPolicy(), currentUser,
                new StockClock(Fixtures.clock()));
    }

    @Test
    void transition_updatesUnitAndRecordsMovementWithCurrentSub() {
        when(currentUser.actor()).thenReturn("stock-sub");
        when(movementRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        BloodUnit unit = Fixtures.unit(1, Fixtures.center(1), BloodGroup.O_NEG, UnitStatus.AVAILABLE, Fixtures.TODAY.plusDays(5));

        StockMovement movement = recorder.transition(unit, UnitStatus.RESERVED, 7L, "urgence");

        assertThat(unit.getStatus()).isEqualTo(UnitStatus.RESERVED);
        assertThat(unit.getUpdatedAt()).isEqualTo(Fixtures.NOW);
        assertThat(movement.getType()).isEqualTo(MovementType.RESERVATION);
        assertThat(movement.getFromStatus()).isEqualTo(UnitStatus.AVAILABLE);
        assertThat(movement.getToStatus()).isEqualTo(UnitStatus.RESERVED);
        assertThat(movement.getOrderId()).isEqualTo(7L);
        assertThat(movement.getReason()).isEqualTo("urgence");
        assertThat(movement.getActor()).isEqualTo("stock-sub");
        assertThat(movement.getUnitCode()).isEqualTo(unit.getCode());
        assertThat(movement.getOccurredAt()).isEqualTo(Fixtures.NOW);
    }

    @Test
    void transition_withoutAuthenticatedUser_recordsSystemActor() {
        when(currentUser.actor()).thenReturn(CurrentUser.SYSTEM);
        BloodUnit unit = Fixtures.unit(1, Fixtures.center(1), BloodGroup.O_NEG, UnitStatus.AVAILABLE, Fixtures.TODAY);

        recorder.transition(unit, UnitStatus.EXPIRED, null, null);

        ArgumentCaptor<StockMovement> saved = ArgumentCaptor.forClass(StockMovement.class);
        verify(movementRepository).save(saved.capture());
        assertThat(saved.getValue().getActor()).isEqualTo("system");
        assertThat(saved.getValue().getType()).isEqualTo(MovementType.EXPIRY);
    }

    @Test
    void recordEntry_hasNoFromStatus() {
        BloodUnit unit = Fixtures.unit(1, Fixtures.center(1), BloodGroup.O_NEG, UnitStatus.AVAILABLE, Fixtures.TODAY);

        recorder.recordEntry(unit, "event:bag.qualified");

        ArgumentCaptor<StockMovement> saved = ArgumentCaptor.forClass(StockMovement.class);
        verify(movementRepository).save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(MovementType.ENTRY);
        assertThat(saved.getValue().getFromStatus()).isNull();
        assertThat(saved.getValue().getToStatus()).isEqualTo(UnitStatus.AVAILABLE);
        assertThat(saved.getValue().getActor()).isEqualTo("event:bag.qualified");
    }

    @Test
    void forbiddenTransition_changesNothingAndRecordsNothing() {
        BloodUnit unit = Fixtures.unit(1, Fixtures.center(1), BloodGroup.O_NEG, UnitStatus.DELIVERED, Fixtures.TODAY);

        assertThatThrownBy(() -> recorder.transition(unit, UnitStatus.AVAILABLE, null, null, "x"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
        assertThat(unit.getStatus()).isEqualTo(UnitStatus.DELIVERED);
        verify(movementRepository, never()).save(any());
    }
}
