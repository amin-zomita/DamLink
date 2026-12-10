package com.damlink.stock.repository;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.OrderLine;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StockLevelAlertState;
import com.damlink.stock.domain.StockMovement;
import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.domain.Urgency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Requêtes personnalisées et contraintes d'unicité (guide §13.1), sur H2. */
@DataJpaTest(properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@ActiveProfiles("test")
class RepositoryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    @Autowired
    private TestEntityManager em;
    @Autowired
    private BloodUnitRepository unitRepository;
    @Autowired
    private OrderLineRepository orderLineRepository;
    @Autowired
    private HospitalOrderRepository orderRepository;
    @Autowired
    private StockMovementRepository movementRepository;
    @Autowired
    private StockLevelAlertStateRepository alertStateRepository;

    private StorageCenter tunis;
    private StorageCenter sfax;
    private int sequence;

    @BeforeEach
    void setUp() {
        tunis = center("CNTS-TUNIS");
        sfax = center("CRTS-SFAX");
    }

    @Test
    void fefo_returnsAvailableNonExpiredSameCenterGroupAndType_byExpiryThenId_limited() {
        BloodUnit late = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 20);
        BloodUnit soonA = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 5);
        BloodUnit soonB = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 5);
        BloodUnit today = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 0);
        unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, -1);    // périmée
        unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.RESERVED, 1);      // pas AVAILABLE
        unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.QUARANTINED, 1);
        unit(tunis, BloodGroup.O_NEG, ProductType.PLASMA, UnitStatus.AVAILABLE, 1);        // autre type
        unit(tunis, BloodGroup.A_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 1);     // autre groupe
        unit(sfax, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 1);      // autre centre

        List<BloodUnit> all = unitRepository.findFefoCandidates(tunis.getId(), BloodGroup.O_NEG, ProductType.RED_CELLS, TODAY, 10);
        List<BloodUnit> two = unitRepository.findFefoCandidates(tunis.getId(), BloodGroup.O_NEG, ProductType.RED_CELLS, TODAY, 2);

        assertThat(all).containsExactly(today, soonA, soonB, late);
        assertThat(two).containsExactly(today, soonA);
    }

    @Test
    void countAvailable_allProductTypes_andCountAvailableForProduct() {
        unit(tunis, BloodGroup.AB_POS, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 3);
        unit(tunis, BloodGroup.AB_POS, ProductType.PLASMA, UnitStatus.AVAILABLE, 300);
        unit(tunis, BloodGroup.AB_POS, ProductType.RED_CELLS, UnitStatus.AVAILABLE, -1);
        unit(tunis, BloodGroup.AB_POS, ProductType.RED_CELLS, UnitStatus.RESERVED, 3);

        assertThat(unitRepository.countAvailable(tunis.getId(), BloodGroup.AB_POS, TODAY)).isEqualTo(2);
        assertThat(unitRepository.countAvailableForProduct(tunis.getId(), BloodGroup.AB_POS, ProductType.RED_CELLS, TODAY)).isEqualTo(1);
        assertThat(unitRepository.countAvailable(sfax.getId(), BloodGroup.AB_POS, TODAY)).isZero();
    }

    @Test
    void aggregate_countsAvailableNonExpiredByCenterAndGroup() {
        unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 3);
        unit(tunis, BloodGroup.O_NEG, ProductType.PLASMA, UnitStatus.AVAILABLE, 3);
        unit(tunis, BloodGroup.A_POS, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 3);
        unit(tunis, BloodGroup.A_POS, ProductType.RED_CELLS, UnitStatus.EXPIRED, -3);
        unit(sfax, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, -1);

        assertThat(unitRepository.countAvailableByCenterAndGroup(TODAY)).containsExactlyInAnyOrder(
                new StockCount(tunis.getId(), BloodGroup.O_NEG, 2),
                new StockCount(tunis.getId(), BloodGroup.A_POS, 1));
    }

    @Test
    void search_filtersAndPaginates_withRequestedSort() {
        BloodUnit b = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 9);
        BloodUnit a = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 2);
        unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.QUARANTINED, 1);
        unit(sfax, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 1);

        Page<BloodUnit> page = unitRepository.search(BloodGroup.O_NEG, UnitStatus.AVAILABLE, null, tunis.getId(),
                PageRequest.of(0, 1, Sort.by("expiryDate")));
        Page<BloodUnit> unfiltered = unitRepository.search(null, null, null, null, PageRequest.of(0, 50));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).containsExactly(a);
        assertThat(unitRepository.search(BloodGroup.O_NEG, UnitStatus.AVAILABLE, null, tunis.getId(),
                PageRequest.of(1, 1, Sort.by("expiryDate"))).getContent()).containsExactly(b);
        assertThat(unfiltered.getTotalElements()).isEqualTo(4);
    }

    @Test
    void findOutdated_onlyGivenStatusesBeforeToday() {
        BloodUnit expiredAvailable = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, -1);
        BloodUnit expiredReserved = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.RESERVED, -5);
        unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.QUARANTINED, -1);
        unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 0);

        assertThat(unitRepository.findOutdated(EnumSet.of(UnitStatus.AVAILABLE, UnitStatus.RESERVED), TODAY))
                .containsExactly(expiredAvailable, expiredReserved);
    }

    @Test
    void unitCode_isUnique() {
        BloodUnit first = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 5);
        BloodUnit duplicate = newUnit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.AVAILABLE, 5);
        duplicate.setCode(first.getCode());

        assertThatThrownBy(() -> unitRepository.saveAndFlush(duplicate)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void orderLineUnit_isUnique_andConstraintNameIsRecognisable() {
        BloodUnit unit = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.RESERVED, 5);
        HospitalOrder first = order(1L, OrderStatus.RESERVED);
        HospitalOrder second = order(2L, OrderStatus.RESERVED);
        orderLineRepository.saveAndFlush(new OrderLine(first, unit, NOW));

        assertThatThrownBy(() -> orderLineRepository.saveAndFlush(new OrderLine(second, unit, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(((DataIntegrityViolationException) ex).getMostSpecificCause().getMessage())
                        .containsIgnoringCase(OrderLine.UNIQUE_UNIT));
    }

    @Test
    void alertState_isUniquePerCenterAndGroup() {
        alertStateRepository.saveAndFlush(new StockLevelAlertState(tunis.getId(), BloodGroup.O_NEG));

        assertThat(alertStateRepository.findByCenterIdAndBloodGroup(tunis.getId(), BloodGroup.O_NEG)).isPresent();
        assertThatThrownBy(() -> alertStateRepository.saveAndFlush(new StockLevelAlertState(tunis.getId(), BloodGroup.O_NEG)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void existsByUnitIdAndOrderStatus_andLinesOfOrders() {
        BloodUnit unit = unit(tunis, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.QUARANTINED, 5);
        HospitalOrder reserved = order(1L, OrderStatus.RESERVED);
        orderLineRepository.saveAndFlush(new OrderLine(reserved, unit, NOW));

        assertThat(orderLineRepository.existsByUnitIdAndOrderStatus(unit.getId(), OrderStatus.RESERVED)).isTrue();
        assertThat(orderLineRepository.existsByUnitIdAndOrderStatus(unit.getId(), OrderStatus.DELIVERED)).isFalse();
        assertThat(orderLineRepository.findByOrderIdWithUnit(reserved.getId())).singleElement()
                .extracting(l -> l.getUnit().getCode()).isEqualTo(unit.getCode());
        assertThat(orderLineRepository.findByOrderIdsWithUnit(List.of(reserved.getId()))).hasSize(1);
    }

    @Test
    void orders_filteredByStatusAndHospital() {
        order(1L, OrderStatus.PENDING);
        order(1L, OrderStatus.RESERVED);
        order(2L, OrderStatus.PENDING);

        assertThat(orderRepository.search(OrderStatus.PENDING, null, null, null, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(2);
        assertThat(orderRepository.search(null, 1L, null, null, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(2);
        assertThat(orderRepository.search(OrderStatus.PENDING, 2L, BloodGroup.O_NEG, Urgency.URGENT, PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(1);
    }

    @Test
    void movements_byUnitCode_inChronologicalOrder() {
        movement("DL-2026-000001", MovementType.RESERVATION, NOW.plusSeconds(60));
        movement("DL-2026-000001", MovementType.ENTRY, NOW);
        movement("DL-2026-000002", MovementType.ENTRY, NOW);

        assertThat(movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc("DL-2026-000001"))
                .extracting(StockMovement::getType).containsExactly(MovementType.ENTRY, MovementType.RESERVATION);
    }

    private StorageCenter center(String code) {
        StorageCenter center = new StorageCenter();
        center.setCode(code);
        center.setName(code);
        center.setCity("Ville");
        center.setLatitude(36.8);
        center.setLongitude(10.1);
        return em.persist(center);
    }

    private BloodUnit newUnit(StorageCenter center, BloodGroup group, ProductType type, UnitStatus status, int expiryOffset) {
        BloodUnit unit = new BloodUnit();
        unit.setCode(String.format("DL-2026-%06d", ++sequence));
        unit.setDonationId((long) sequence);
        unit.setBloodGroup(group);
        unit.setProductType(type);
        unit.setCollectedAt(NOW.minusSeconds(86_400));
        unit.setQualifiedAt(NOW);
        unit.setExpiryDate(TODAY.plusDays(expiryOffset));
        unit.setStatus(status);
        unit.setCenter(center);
        unit.setCreatedAt(NOW);
        unit.setUpdatedAt(NOW);
        return unit;
    }

    private BloodUnit unit(StorageCenter center, BloodGroup group, ProductType type, UnitStatus status, int expiryOffset) {
        return em.persist(newUnit(center, group, type, status, expiryOffset));
    }

    private HospitalOrder order(Long hospitalId, OrderStatus status) {
        HospitalOrder order = new HospitalOrder();
        order.setHospitalId(hospitalId);
        order.setCreatedBy("sub");
        order.setCenterId(tunis.getId());
        order.setBloodGroup(BloodGroup.O_NEG);
        order.setProductType(ProductType.RED_CELLS);
        order.setQuantity(1);
        order.setUrgency(Urgency.URGENT);
        order.setStatus(status);
        order.setCreatedAt(NOW);
        order.setUpdatedAt(NOW);
        return em.persist(order);
    }

    private void movement(String code, MovementType type, Instant at) {
        StockMovement m = new StockMovement();
        m.setUnitId(1L);
        m.setUnitCode(code);
        m.setType(type);
        m.setToStatus(UnitStatus.AVAILABLE);
        m.setActor("system");
        m.setOccurredAt(at);
        em.persist(m);
    }
}
