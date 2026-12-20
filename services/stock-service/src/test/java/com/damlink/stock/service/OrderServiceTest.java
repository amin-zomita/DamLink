package com.damlink.stock.service;

import com.damlink.stock.client.TransfusionClient;
import com.damlink.stock.config.StockProperties;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.OrderLine;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StockMovement;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.domain.Urgency;
import com.damlink.stock.dto.CreateOrderRequest;
import com.damlink.stock.dto.OrderResponse;
import com.damlink.stock.dto.OrderStatusUpdateRequest;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.ForbiddenOperationException;
import com.damlink.stock.exception.InvalidRequestException;
import com.damlink.stock.exception.RemoteServiceUnavailableException;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.HospitalOrderRepository;
import com.damlink.stock.repository.OrderLineRepository;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Règles des commandes (contrat §1.3, §5) : pour chaque règle, un cas accepté et un cas refusé. */
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private HospitalOrderRepository orderRepository;
    @Mock
    private OrderLineRepository orderLineRepository;
    @Mock
    private BloodUnitRepository unitRepository;
    @Mock
    private StorageCenterRepository centerRepository;
    @Mock
    private StockMovementRepository movementRepository;
    @Mock
    private StockLevelMonitor stockLevelMonitor;
    @Mock
    private CurrentUser currentUser;
    @Mock
    private TransfusionClient transfusionClient;

    private final StockProperties properties = new StockProperties();
    private final StorageCenter center = Fixtures.center(1);
    private final List<StockMovement> movements = new ArrayList<>();
    private OrderService service;

    @BeforeEach
    void setUp() {
        StockClock clock = new StockClock(Fixtures.clock());
        MovementRecorder recorder = new MovementRecorder(movementRepository, new UnitStatusPolicy(), currentUser, clock);
        service = new OrderService(orderRepository, orderLineRepository, unitRepository, centerRepository,
                new OrderStatusPolicy(), recorder, stockLevelMonitor, new HospitalVerifier(properties, transfusionClient), properties,
                clock, currentUser, new TransactionTemplate(mock(PlatformTransactionManager.class)));
        lenient().when(currentUser.actor()).thenReturn("stock-sub");
        lenient().when(movementRepository.save(any())).thenAnswer(inv -> {
            movements.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
    }

    private void asHospital(long hospitalId) {
        lenient().when(currentUser.hasRole("STOCK_MANAGER")).thenReturn(false);
        lenient().when(currentUser.requireHospitalId()).thenReturn(hospitalId);
        lenient().when(currentUser.id()).thenReturn("hospital-sub");
    }

    private void asStockManager() {
        lenient().when(currentUser.hasRole("STOCK_MANAGER")).thenReturn(true);
    }

    private static CreateOrderRequest request(int quantity, Long centerId) {
        return new CreateOrderRequest(BloodGroup.O_NEG, ProductType.RED_CELLS, quantity, Urgency.URGENT, centerId, "Bloc 3");
    }

    private static OrderStatusUpdateRequest to(OrderStatus status, String reason) {
        return new OrderStatusUpdateRequest(status, reason);
    }

    @Nested
    class Create {

        @Test
        void enoughStock_createsPendingOrderWithClaimHospitalAndSub() {
            asHospital(1L);
            when(centerRepository.findById(1L)).thenReturn(Optional.of(center));
            when(unitRepository.countAvailableForProduct(1L, BloodGroup.O_NEG, ProductType.RED_CELLS, Fixtures.TODAY)).thenReturn(5L);
            when(orderRepository.save(any())).thenAnswer(inv -> {
                HospitalOrder o = inv.getArgument(0);
                o.setId(42L);
                return o;
            });

            OrderResponse created = service.create(request(2, null));

            assertThat(created.id()).isEqualTo(42L);
            assertThat(created.hospitalId()).isEqualTo(1L);
            assertThat(created.centerId()).isEqualTo(1L);
            assertThat(created.status()).isEqualTo(OrderStatus.PENDING);
            assertThat(created.createdAt()).isEqualTo(Fixtures.NOW);
            ArgumentCaptor<HospitalOrder> saved = ArgumentCaptor.forClass(HospitalOrder.class);
            verify(orderRepository).save(saved.capture());
            assertThat(saved.getValue().getCreatedBy()).isEqualTo("hospital-sub");
            verify(unitRepository, never()).findFefoCandidates(anyLong(), any(), any(), any(), anyInt());
        }

        @Test
        void notEnoughStock_isRefusedWithInsufficientStock() {
            asHospital(1L);
            when(centerRepository.findById(1L)).thenReturn(Optional.of(center));
            when(unitRepository.countAvailableForProduct(1L, BloodGroup.O_NEG, ProductType.RED_CELLS, Fixtures.TODAY)).thenReturn(1L);

            assertThatThrownBy(() -> service.create(request(2, 1L)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INSUFFICIENT_STOCK");
            verify(orderRepository, never()).save(any());
        }

        @Test
        void unknownOrInactiveCenter_isValidationErrorOnCenterId() {
            asHospital(1L);
            StorageCenter inactive = Fixtures.center(2);
            inactive.setActive(false);
            when(centerRepository.findById(2L)).thenReturn(Optional.of(inactive));
            when(centerRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.create(request(1, 99L)))
                    .isInstanceOf(InvalidRequestException.class).extracting("field").isEqualTo("centerId");
            assertThatThrownBy(() -> service.create(request(1, 2L)))
                    .isInstanceOf(InvalidRequestException.class).extracting("field").isEqualTo("centerId");
        }

        @Test
        void tokenWithoutHospitalClaim_isForbiddenHospitalClaimMissing() {
            when(currentUser.requireHospitalId()).thenThrow(new ForbiddenOperationException(
                    ForbiddenOperationException.HOSPITAL_CLAIM_MISSING, "absent"));

            assertThatThrownBy(() -> service.create(request(1, null)))
                    .isInstanceOf(ForbiddenOperationException.class)
                    .extracting("code").isEqualTo("HOSPITAL_CLAIM_MISSING");
            verify(orderRepository, never()).save(any());
        }

        @Test
        void hospitalVerificationEnabled_remoteDown_refusesWith503BeforeAnyDatabaseAccess() {
            asHospital(1L);
            properties.getHospitalVerification().setEnabled(true);
            when(transfusionClient.getHospital(1L)).thenThrow(new RemoteServiceUnavailableException("MS5 en panne"));

            assertThatThrownBy(() -> service.create(request(1, null)))
                    .isInstanceOf(RemoteServiceUnavailableException.class);
            verify(centerRepository, never()).findById(any());
            verify(orderRepository, never()).save(any());
        }
    }

    @Nested
    class Reserve {

        @Test
        void fefo_reservesTheFirstUnitsReturned_createsLinesAndMovements_andChecksLevel() {
            asStockManager();
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.PENDING, BloodGroup.O_NEG, 2);
            BloodUnit first = Fixtures.unit(10, center, BloodGroup.O_NEG, UnitStatus.AVAILABLE, Fixtures.TODAY.plusDays(3));
            BloodUnit second = Fixtures.unit(11, center, BloodGroup.O_NEG, UnitStatus.AVAILABLE, Fixtures.TODAY.plusDays(8));
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
            when(unitRepository.findFefoCandidates(1L, BloodGroup.O_NEG, ProductType.RED_CELLS, Fixtures.TODAY, 2))
                    .thenReturn(List.of(first, second));

            service.changeStatus(5L, to(OrderStatus.RESERVED, null));

            assertThat(order.getStatus()).isEqualTo(OrderStatus.RESERVED);
            assertThat(order.getReservedAt()).isEqualTo(Fixtures.NOW);
            assertThat(first.getStatus()).isEqualTo(UnitStatus.RESERVED);
            assertThat(second.getStatus()).isEqualTo(UnitStatus.RESERVED);
            ArgumentCaptor<OrderLine> lines = ArgumentCaptor.forClass(OrderLine.class);
            verify(orderLineRepository, times(2)).saveAndFlush(lines.capture());
            assertThat(lines.getAllValues()).extracting(l -> l.getUnit().getCode())
                    .containsExactly(first.getCode(), second.getCode());
            assertThat(movements).extracting(StockMovement::getType)
                    .containsExactly(MovementType.RESERVATION, MovementType.RESERVATION);
            assertThat(movements).allSatisfy(m -> {
                assertThat(m.getOrderId()).isEqualTo(5L);
                assertThat(m.getActor()).isEqualTo("stock-sub");
            });
            verify(stockLevelMonitor).check(center, BloodGroup.O_NEG);
            verify(orderRepository).saveAndFlush(order);
        }

        @Test
        void fewerUnitsThanQuantity_isInsufficientStock_andNothingIsReserved() {
            asStockManager();
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.PENDING, BloodGroup.O_NEG, 2);
            BloodUnit only = Fixtures.unit(10, center, BloodGroup.O_NEG, UnitStatus.AVAILABLE, Fixtures.TODAY.plusDays(3));
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
            when(unitRepository.findFefoCandidates(1L, BloodGroup.O_NEG, ProductType.RED_CELLS, Fixtures.TODAY, 2))
                    .thenReturn(List.of(only));

            assertThatThrownBy(() -> service.changeStatus(5L, to(OrderStatus.RESERVED, null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INSUFFICIENT_STOCK");
            assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
            assertThat(only.getStatus()).isEqualTo(UnitStatus.AVAILABLE);
            assertThat(movements).isEmpty();
            verify(orderLineRepository, never()).saveAndFlush(any());
            verify(orderRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Deliver {

        @Test
        void allUnitsReservedAndValid_areDeliveredToTheOrderingHospital() {
            asStockManager();
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.RESERVED, BloodGroup.O_NEG, 2);
            BloodUnit a = Fixtures.unit(10, center, BloodGroup.O_NEG, UnitStatus.RESERVED, Fixtures.TODAY);
            BloodUnit b = Fixtures.unit(11, center, BloodGroup.O_NEG, UnitStatus.RESERVED, Fixtures.TODAY.plusDays(4));
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
            when(orderLineRepository.findByOrderIdWithUnit(5L)).thenReturn(List.of(Fixtures.line(1, order, a), Fixtures.line(2, order, b)));

            OrderResponse response = service.changeStatus(5L, to(OrderStatus.DELIVERED, null));

            assertThat(response.status()).isEqualTo(OrderStatus.DELIVERED);
            assertThat(order.getDeliveredAt()).isEqualTo(Fixtures.NOW);
            assertThat(List.of(a, b)).allSatisfy(u -> {
                assertThat(u.getStatus()).isEqualTo(UnitStatus.DELIVERED);
                assertThat(u.getDeliveredToHospitalId()).isEqualTo(1L);
            });
            assertThat(movements).extracting(StockMovement::getType).containsOnly(MovementType.DELIVERY);
            verify(orderLineRepository, never()).deleteAll(any());
        }

        @Test
        void expiredOrQuarantinedUnit_blocksDelivery_listsCodes_andChangesNothing() {
            asStockManager();
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.RESERVED, BloodGroup.O_NEG, 3);
            BloodUnit ok = Fixtures.unit(10, center, BloodGroup.O_NEG, UnitStatus.RESERVED, Fixtures.TODAY.plusDays(4));
            BloodUnit expired = Fixtures.unit(11, center, BloodGroup.O_NEG, UnitStatus.RESERVED, Fixtures.TODAY.minusDays(1));
            BloodUnit quarantined = Fixtures.unit(12, center, BloodGroup.O_NEG, UnitStatus.QUARANTINED, Fixtures.TODAY.plusDays(9));
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
            when(orderLineRepository.findByOrderIdWithUnit(5L)).thenReturn(List.of(
                    Fixtures.line(1, order, ok), Fixtures.line(2, order, expired), Fixtures.line(3, order, quarantined)));

            assertThatThrownBy(() -> service.changeStatus(5L, to(OrderStatus.DELIVERED, null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining(expired.getCode())
                    .hasMessageContaining(quarantined.getCode())
                    .hasMessageNotContaining(ok.getCode())
                    .extracting("code").isEqualTo("UNIT_NOT_DELIVERABLE");
            assertThat(order.getStatus()).isEqualTo(OrderStatus.RESERVED);
            assertThat(ok.getStatus()).isEqualTo(UnitStatus.RESERVED);
            assertThat(movements).isEmpty();
        }
    }

    @Nested
    class CancelRejectRelease {

        @Test
        void owningHospitalCancelsReservedOrder_unitsReleased_linesDeleted() {
            asHospital(1L);
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.RESERVED, BloodGroup.O_NEG, 2);
            order.setReservedAt(Fixtures.NOW);
            BloodUnit reserved = Fixtures.unit(10, center, BloodGroup.O_NEG, UnitStatus.RESERVED, Fixtures.TODAY.plusDays(4));
            BloodUnit quarantined = Fixtures.unit(11, center, BloodGroup.O_NEG, UnitStatus.QUARANTINED, Fixtures.TODAY.plusDays(4));
            List<OrderLine> lines = List.of(Fixtures.line(1, order, reserved), Fixtures.line(2, order, quarantined));
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
            when(orderLineRepository.findByOrderIdWithUnit(5L)).thenReturn(lines);

            service.changeStatus(5L, to(OrderStatus.CANCELLED, null));

            assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
            assertThat(order.getReservedAt()).isNull();
            assertThat(reserved.getStatus()).isEqualTo(UnitStatus.AVAILABLE);
            assertThat(quarantined.getStatus()).isEqualTo(UnitStatus.QUARANTINED);
            assertThat(movements).singleElement().satisfies(m -> {
                assertThat(m.getType()).isEqualTo(MovementType.RELEASE);
                assertThat(m.getUnitCode()).isEqualTo(reserved.getCode());
            });
            verify(orderLineRepository).deleteAll(lines);
            verify(stockLevelMonitor).check(1L, BloodGroup.O_NEG);
        }

        @Test
        void anotherHospital_cannotCancel() {
            asHospital(2L);
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.PENDING, BloodGroup.O_NEG, 2);
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));

            assertThatThrownBy(() -> service.changeStatus(5L, to(OrderStatus.CANCELLED, null)))
                    .isInstanceOf(ForbiddenOperationException.class)
                    .extracting("code").isEqualTo("FORBIDDEN");
            assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        }

        @Test
        void hospital_cannotAskAnotherTargetThanCancelled() {
            asHospital(1L);
            when(orderRepository.findById(5L)).thenReturn(Optional.of(Fixtures.order(5, 1, OrderStatus.PENDING, BloodGroup.O_NEG, 2)));

            assertThatThrownBy(() -> service.changeStatus(5L, to(OrderStatus.RESERVED, null)))
                    .isInstanceOf(ForbiddenOperationException.class);
        }

        @Test
        void stockManager_cannotCancel_invalidTransition409() {
            asStockManager();
            when(orderRepository.findById(5L)).thenReturn(Optional.of(Fixtures.order(5, 1, OrderStatus.PENDING, BloodGroup.O_NEG, 2)));

            assertThatThrownBy(() -> service.changeStatus(5L, to(OrderStatus.CANCELLED, null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
        }

        @Test
        void reject_withReason_releasesUnitsAndStoresReason() {
            asStockManager();
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.RESERVED, BloodGroup.O_NEG, 1);
            BloodUnit reserved = Fixtures.unit(10, center, BloodGroup.O_NEG, UnitStatus.RESERVED, Fixtures.TODAY.plusDays(4));
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
            when(orderLineRepository.findByOrderIdWithUnit(5L)).thenReturn(List.of(Fixtures.line(1, order, reserved)));

            service.changeStatus(5L, to(OrderStatus.REJECTED, "Commande en double"));

            assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
            assertThat(order.getStatusReason()).isEqualTo("Commande en double");
            assertThat(reserved.getStatus()).isEqualTo(UnitStatus.AVAILABLE);
            assertThat(movements).singleElement().extracting(StockMovement::getReason).isEqualTo("Commande en double");
        }

        @Test
        void reject_withoutReason_isValidationErrorOnReason() {
            asStockManager();
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.PENDING, BloodGroup.O_NEG, 1);
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));

            assertThatThrownBy(() -> service.changeStatus(5L, to(OrderStatus.REJECTED, "  ")))
                    .isInstanceOf(InvalidRequestException.class)
                    .extracting("field").isEqualTo("reason");
            assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        }

        @Test
        void backToPending_requiresReason_thenReleases() {
            asStockManager();
            HospitalOrder order = Fixtures.order(5, 1, OrderStatus.RESERVED, BloodGroup.O_NEG, 1);
            BloodUnit reserved = Fixtures.unit(10, center, BloodGroup.O_NEG, UnitStatus.RESERVED, Fixtures.TODAY.plusDays(4));
            when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
            lenient().when(orderLineRepository.findByOrderIdWithUnit(5L)).thenReturn(List.of(Fixtures.line(1, order, reserved)));

            assertThatThrownBy(() -> service.changeStatus(5L, to(OrderStatus.PENDING, null)))
                    .isInstanceOf(InvalidRequestException.class);
            assertThat(reserved.getStatus()).isEqualTo(UnitStatus.RESERVED);

            service.changeStatus(5L, to(OrderStatus.PENDING, "Unite en quarantaine, a re-preparer"));

            assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
            assertThat(order.getReservedAt()).isNull();
            assertThat(reserved.getStatus()).isEqualTo(UnitStatus.AVAILABLE);
        }

        @Test
        void terminalOrder_cannotChangeAnymore() {
            asHospital(1L);
            when(orderRepository.findById(5L)).thenReturn(Optional.of(Fixtures.order(5, 1, OrderStatus.DELIVERED, BloodGroup.O_NEG, 1)));

            assertThatThrownBy(() -> service.changeStatus(5L, to(OrderStatus.CANCELLED, null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
        }
    }

    @Nested
    class Read {

        @Test
        void hospital_readsOwnOrder_butNotAnotherOne() {
            asHospital(1L);
            when(orderRepository.findById(5L)).thenReturn(Optional.of(Fixtures.order(5, 1, OrderStatus.PENDING, BloodGroup.O_NEG, 1)));
            when(orderRepository.findById(6L)).thenReturn(Optional.of(Fixtures.order(6, 2, OrderStatus.PENDING, BloodGroup.O_NEG, 1)));

            assertThat(service.get(5L).id()).isEqualTo(5L);
            assertThatThrownBy(() -> service.get(6L)).isInstanceOf(ForbiddenOperationException.class);
        }

        @Test
        void hospitalSearch_replacesHospitalFilterWithItsClaim() {
            asHospital(1L);
            when(orderRepository.search(any(), eq(1L), any(), any(), any()))
                    .thenReturn(org.springframework.data.domain.Page.empty());

            service.search(null, 2L, null, null, org.springframework.data.domain.Pageable.unpaged());

            verify(orderRepository).search(null, 1L, null, null, org.springframework.data.domain.Pageable.unpaged());
        }
    }
}
