package com.damlink.stock.service;

import com.damlink.stock.config.StockProperties;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StockMovement;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.dto.StockLevelResponse;
import com.damlink.stock.dto.UnitResponse;
import com.damlink.stock.dto.UnitStatusUpdateRequest;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.ForbiddenOperationException;
import com.damlink.stock.exception.ResourceNotFoundException;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.OrderLineRepository;
import com.damlink.stock.repository.StockCount;
import com.damlink.stock.repository.StockMovementRepository;
import com.damlink.stock.repository.StorageCenterRepository;
import com.damlink.stock.security.CurrentUser;
import com.damlink.stock.support.Fixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Règles des unités (contrat §1.2) : quarantaine, levée, destruction, entrée, péremption, lecture. */
@ExtendWith(MockitoExtension.class)
class UnitServiceTest {

    @Mock
    private BloodUnitRepository unitRepository;
    @Mock
    private StorageCenterRepository centerRepository;
    @Mock
    private OrderLineRepository orderLineRepository;
    @Mock
    private StockMovementRepository movementRepository;
    @Mock
    private StockLevelMonitor stockLevelMonitor;
    @Mock
    private CurrentUser currentUser;

    private final StockProperties properties = new StockProperties();
    private final StorageCenter center = Fixtures.center(1);
    private final List<StockMovement> movements = new ArrayList<>();
    private UnitService service;

    @BeforeEach
    void setUp() {
        StockClock clock = new StockClock(Fixtures.clock());
        MovementRecorder recorder = new MovementRecorder(movementRepository, new UnitStatusPolicy(), currentUser, clock);
        service = new UnitService(unitRepository, centerRepository, orderLineRepository, movementRepository, recorder,
                stockLevelMonitor, properties, clock, currentUser);
        lenient().when(currentUser.actor()).thenReturn("stock-sub");
        lenient().when(movementRepository.save(any())).thenAnswer(inv -> {
            movements.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
    }

    private BloodUnit stored(UnitStatus status, LocalDate expiry) {
        BloodUnit unit = Fixtures.unit(10, center, BloodGroup.O_NEG, status, expiry);
        lenient().when(unitRepository.findByCode(unit.getCode())).thenReturn(Optional.of(unit));
        return unit;
    }

    private static UnitStatusUpdateRequest to(UnitStatus status) {
        return new UnitStatusUpdateRequest(status, "Controle visuel");
    }

    @Nested
    class Quarantine {

        @Test
        void availableUnit_goesToQuarantine_withMovementAndLevelCheck() {
            BloodUnit unit = stored(UnitStatus.AVAILABLE, Fixtures.TODAY.plusDays(5));

            UnitResponse response = service.changeStatus(unit.getCode(), to(UnitStatus.QUARANTINED));

            assertThat(response.status()).isEqualTo(UnitStatus.QUARANTINED);
            assertThat(movements).singleElement().satisfies(m -> {
                assertThat(m.getType()).isEqualTo(MovementType.QUARANTINE);
                assertThat(m.getReason()).isEqualTo("Controle visuel");
            });
            verify(stockLevelMonitor).check(center, BloodGroup.O_NEG);
        }

        @Test
        void deliveredUnit_cannotBeQuarantined() {
            BloodUnit unit = stored(UnitStatus.DELIVERED, Fixtures.TODAY.plusDays(5));

            assertThatThrownBy(() -> service.changeStatus(unit.getCode(), to(UnitStatus.QUARANTINED)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
            assertThat(movements).isEmpty();
        }

        @Test
        void nonManualTarget_isInvalidTransition() {
            BloodUnit unit = stored(UnitStatus.AVAILABLE, Fixtures.TODAY.plusDays(5));

            assertThatThrownBy(() -> service.changeStatus(unit.getCode(), to(UnitStatus.RESERVED)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
            assertThat(unit.getStatus()).isEqualTo(UnitStatus.AVAILABLE);
        }
    }

    @Nested
    class LiftQuarantine {

        @Test
        void notInAnyReservedOrder_becomesAvailable() {
            BloodUnit unit = stored(UnitStatus.QUARANTINED, Fixtures.TODAY.plusDays(5));
            when(orderLineRepository.existsByUnitIdAndOrderStatus(10L, OrderStatus.RESERVED)).thenReturn(false);

            assertThat(service.changeStatus(unit.getCode(), to(UnitStatus.AVAILABLE)).status()).isEqualTo(UnitStatus.AVAILABLE);
            assertThat(movements).singleElement().extracting(StockMovement::getType).isEqualTo(MovementType.QUARANTINE_LIFTED);
        }

        @Test
        void stillInReservedOrder_becomesReservedAgain() {
            BloodUnit unit = stored(UnitStatus.QUARANTINED, Fixtures.TODAY.plusDays(5));
            when(orderLineRepository.existsByUnitIdAndOrderStatus(10L, OrderStatus.RESERVED)).thenReturn(true);

            assertThat(service.changeStatus(unit.getCode(), to(UnitStatus.AVAILABLE)).status()).isEqualTo(UnitStatus.RESERVED);
            assertThat(movements).singleElement().extracting(StockMovement::getType).isEqualTo(MovementType.QUARANTINE_LIFTED);
        }

        @Test
        void expiredUnit_cannotBeLifted() {
            BloodUnit unit = stored(UnitStatus.QUARANTINED, Fixtures.TODAY.minusDays(1));

            assertThatThrownBy(() -> service.changeStatus(unit.getCode(), to(UnitStatus.AVAILABLE)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("UNIT_EXPIRED");
            assertThat(unit.getStatus()).isEqualTo(UnitStatus.QUARANTINED);
            assertThat(movements).isEmpty();
        }

        @Test
        void liftFromAnotherStatusThanQuarantined_isInvalidTransition() {
            BloodUnit unit = stored(UnitStatus.RESERVED, Fixtures.TODAY.plusDays(5));

            assertThatThrownBy(() -> service.changeStatus(unit.getCode(), to(UnitStatus.AVAILABLE)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
            assertThat(unit.getStatus()).isEqualTo(UnitStatus.RESERVED);
        }
    }

    @Nested
    class Destroy {

        @Test
        void expiredUnit_isDestroyed() {
            BloodUnit unit = stored(UnitStatus.EXPIRED, Fixtures.TODAY.minusDays(3));

            assertThat(service.changeStatus(unit.getCode(), to(UnitStatus.DESTROYED)).status()).isEqualTo(UnitStatus.DESTROYED);
            assertThat(movements).singleElement().extracting(StockMovement::getType).isEqualTo(MovementType.DESTRUCTION);
        }

        @Test
        void reservedUnit_cannotBeDestroyed() {
            BloodUnit unit = stored(UnitStatus.RESERVED, Fixtures.TODAY.plusDays(3));

            assertThatThrownBy(() -> service.changeStatus(unit.getCode(), to(UnitStatus.DESTROYED)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
        }

        @Test
        void unknownUnit_isNotFound() {
            when(unitRepository.findByCode("INCONNU")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.changeStatus("INCONNU", to(UnitStatus.DESTROYED)))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    class Expiry {

        @Test
        void outdatedAvailableAndReservedUnits_becomeExpired_withMovement_andLevelChecked() {
            BloodUnit available = Fixtures.unit(10, center, BloodGroup.O_NEG, UnitStatus.AVAILABLE, Fixtures.TODAY.minusDays(1));
            BloodUnit reserved = Fixtures.unit(11, center, BloodGroup.A_POS, UnitStatus.RESERVED, Fixtures.TODAY.minusDays(2));
            when(unitRepository.findOutdated(EnumSet.of(UnitStatus.AVAILABLE, UnitStatus.RESERVED), Fixtures.TODAY))
                    .thenReturn(List.of(available, reserved));

            int count = service.expireOutdatedUnits(Fixtures.TODAY);

            assertThat(count).isEqualTo(2);
            assertThat(available.getStatus()).isEqualTo(UnitStatus.EXPIRED);
            assertThat(reserved.getStatus()).isEqualTo(UnitStatus.EXPIRED);
            assertThat(movements).extracting(StockMovement::getType).containsOnly(MovementType.EXPIRY);
            assertThat(movements).extracting(StockMovement::getActor).containsOnly("system");
            verify(stockLevelMonitor).check(center, BloodGroup.O_NEG);
            verify(stockLevelMonitor, never()).check(center, BloodGroup.A_POS);
        }

        @Test
        void nothingOutdated_changesNothing() {
            when(unitRepository.findOutdated(any(), any())).thenReturn(List.of());

            assertThat(service.expireOutdatedUnits(Fixtures.TODAY)).isZero();
            assertThat(movements).isEmpty();
            verify(stockLevelMonitor, never()).check(any(StorageCenter.class), any());
        }
    }

    @Nested
    class Entry {

        @Test
        void qualifiedUnit_isCreatedAvailable_withDefaults_entryMovement_andLevelCheck() {
            when(unitRepository.existsByCode("DL-2026-000042")).thenReturn(false);
            when(centerRepository.findById(1L)).thenReturn(Optional.of(center));
            Instant collectedAt = Instant.parse("2026-12-08T23:30:00Z");   // 9 décembre à Tunis

            Optional<UnitResponse> created = service.addQualifiedUnit(new QualifiedUnitCommand("DL-2026-000042", 42L,
                    BloodGroup.O_NEG, null, collectedAt, Fixtures.NOW, null, null), "event:bag.qualified");

            assertThat(created).isPresent();
            assertThat(created.get().status()).isEqualTo(UnitStatus.AVAILABLE);
            assertThat(created.get().productType()).isEqualTo(ProductType.RED_CELLS);
            assertThat(created.get().expiryDate()).isEqualTo(LocalDate.of(2026, 12, 9).plusDays(42));
            assertThat(movements).singleElement().satisfies(m -> {
                assertThat(m.getType()).isEqualTo(MovementType.ENTRY);
                assertThat(m.getActor()).isEqualTo("event:bag.qualified");
            });
            verify(stockLevelMonitor).check(center, BloodGroup.O_NEG);
        }

        @Test
        void knownBagCode_isIgnored() {
            when(unitRepository.existsByCode("DL-2026-000042")).thenReturn(true);

            Optional<UnitResponse> created = service.addQualifiedUnit(new QualifiedUnitCommand("DL-2026-000042", 42L,
                    BloodGroup.O_NEG, ProductType.PLASMA, Fixtures.NOW, Fixtures.NOW, null, 1L), "event:bag.qualified");

            assertThat(created).isEmpty();
            verify(unitRepository, never()).save(any());
            assertThat(movements).isEmpty();
        }

        @Test
        void inactiveCenter_refusesEntry() {
            StorageCenter inactive = Fixtures.center(2);
            inactive.setActive(false);
            when(unitRepository.existsByCode("DL-2026-000043")).thenReturn(false);
            when(centerRepository.findById(2L)).thenReturn(Optional.of(inactive));

            assertThatThrownBy(() -> service.addQualifiedUnit(new QualifiedUnitCommand("DL-2026-000043", 43L,
                    BloodGroup.O_NEG, null, Fixtures.NOW, Fixtures.NOW, Fixtures.TODAY.plusDays(40), 2L), "event:bag.qualified"))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("CENTER_INACTIVE");
        }
    }

    @Nested
    class Read {

        @Test
        void hospital_readsUnitDeliveredToIt_butNotAnotherOne() {
            BloodUnit unit = stored(UnitStatus.DELIVERED, Fixtures.TODAY.plusDays(5));
            unit.setDeliveredToHospitalId(1L);
            when(currentUser.hasRole("STOCK_MANAGER")).thenReturn(false);
            when(currentUser.requireHospitalId()).thenReturn(1L, 2L);

            assertThat(service.getByCode(unit.getCode()).deliveredToHospitalId()).isEqualTo(1L);
            assertThatThrownBy(() -> service.getByCode(unit.getCode()))
                    .isInstanceOf(ForbiddenOperationException.class)
                    .extracting("code").isEqualTo("FORBIDDEN");
        }

        @Test
        void expiredFlag_isComputedWithTunisDate() {
            BloodUnit unit = stored(UnitStatus.AVAILABLE, Fixtures.TODAY.minusDays(1));
            when(currentUser.hasRole("STOCK_MANAGER")).thenReturn(true);

            assertThat(service.getByCode(unit.getCode()).expired()).isTrue();
        }

        @Test
        void summary_givesEightLinesPerCenter_withCriticalFlag_andUnknownCenterIs404() {
            when(centerRepository.findById(1L)).thenReturn(Optional.of(center));
            when(centerRepository.findById(9L)).thenReturn(Optional.empty());
            when(unitRepository.countAvailableByCenterAndGroup(Fixtures.TODAY))
                    .thenReturn(List.of(new StockCount(1L, BloodGroup.O_NEG, 11L), new StockCount(1L, BloodGroup.A_NEG, 2L)));

            List<StockLevelResponse> levels = service.summary(1L);

            assertThat(levels).hasSize(8);
            assertThat(levels).filteredOn(l -> l.bloodGroup() == BloodGroup.O_NEG).singleElement()
                    .isEqualTo(new StockLevelResponse(1L, "CNTS-TUNIS", BloodGroup.O_NEG, 11, 10, false));
            assertThat(levels).filteredOn(l -> l.bloodGroup() == BloodGroup.A_NEG).singleElement()
                    .extracting(StockLevelResponse::critical).isEqualTo(true);
            assertThatThrownBy(() -> service.summary(9L)).isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void movements_ofUnknownUnit_isNotFound() {
            when(unitRepository.findByCode("INCONNU")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.movements("INCONNU")).isInstanceOf(ResourceNotFoundException.class);
            ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
            verify(movementRepository, never()).findByUnitCodeOrderByOccurredAtAscIdAsc(code.capture());
        }
    }
}
