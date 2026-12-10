package com.damlink.stock.support;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.domain.Urgency;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.HospitalOrderRepository;
import com.damlink.stock.repository.OrderLineRepository;
import com.damlink.stock.repository.ProcessedEventRepository;
import com.damlink.stock.repository.StockLevelAlertStateRepository;
import com.damlink.stock.repository.StockMovementRepository;
import com.damlink.stock.repository.StorageCenterRepository;
import org.springframework.context.ApplicationContext;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Données des tests d'intégration (H2 partagée par toutes les classes @ServiceIntegrationTest) :
 * clear() vide les tables dans l'ordre des clés étrangères, puis les méthodes créent les données.
 * Dates relatives au jour réel (le contexte Spring utilise l'horloge système).
 */
public class DbFixture {

    private final StorageCenterRepository centers;
    private final BloodUnitRepository units;
    private final HospitalOrderRepository orders;
    private final OrderLineRepository lines;
    private final StockMovementRepository movements;
    private final StockLevelAlertStateRepository alertStates;
    private final ProcessedEventRepository processedEvents;
    private int sequence = 100;

    public DbFixture(ApplicationContext context) {
        this.centers = context.getBean(StorageCenterRepository.class);
        this.units = context.getBean(BloodUnitRepository.class);
        this.orders = context.getBean(HospitalOrderRepository.class);
        this.lines = context.getBean(OrderLineRepository.class);
        this.movements = context.getBean(StockMovementRepository.class);
        this.alertStates = context.getBean(StockLevelAlertStateRepository.class);
        this.processedEvents = context.getBean(ProcessedEventRepository.class);
    }

    public static LocalDate today() {
        return LocalDate.now(ZoneId.of("Africa/Tunis"));
    }

    public void clear() {
        lines.deleteAllInBatch();
        movements.deleteAllInBatch();
        orders.deleteAllInBatch();
        units.deleteAllInBatch();
        alertStates.deleteAllInBatch();
        centers.deleteAllInBatch();
        processedEvents.deleteAllInBatch();
    }

    public StorageCenter center(String code, boolean active) {
        StorageCenter center = new StorageCenter();
        center.setCode(code);
        center.setName("Centre " + code);
        center.setCity("Tunis");
        center.setLatitude(36.8065);
        center.setLongitude(10.1815);
        center.setActive(active);
        return centers.save(center);
    }

    public BloodUnit unit(StorageCenter center, BloodGroup group, ProductType type, UnitStatus status, int expiryOffsetDays) {
        BloodUnit unit = new BloodUnit();
        unit.setCode(String.format("DL-2026-%06d", ++sequence));
        unit.setDonationId((long) sequence);
        unit.setBloodGroup(group);
        unit.setProductType(type);
        unit.setCollectedAt(Instant.now().minusSeconds(86_400L * 10));
        unit.setQualifiedAt(Instant.now().minusSeconds(86_400L * 9));
        unit.setExpiryDate(today().plusDays(expiryOffsetDays));
        unit.setStatus(status);
        unit.setCenter(center);
        unit.setCreatedAt(Instant.now());
        unit.setUpdatedAt(Instant.now());
        return units.save(unit);
    }

    /** Unité DELIVERED à un hôpital, avec un code imposé (DL-2026-900003 du contrat §10). */
    public BloodUnit deliveredWithCode(StorageCenter center, String code, long hospitalId) {
        BloodUnit unit = unit(center, BloodGroup.O_POS, ProductType.RED_CELLS, UnitStatus.DELIVERED, 30);
        unit.setCode(code);
        unit.setDeliveredToHospitalId(hospitalId);
        return units.save(unit);
    }

    public BloodUnit available(StorageCenter center, BloodGroup group, int expiryOffsetDays) {
        return unit(center, group, ProductType.RED_CELLS, UnitStatus.AVAILABLE, expiryOffsetDays);
    }

    public HospitalOrder pendingOrder(StorageCenter center, long hospitalId, BloodGroup group, int quantity) {
        HospitalOrder order = new HospitalOrder();
        order.setHospitalId(hospitalId);
        order.setCreatedBy("hospital-sub");
        order.setCenterId(center.getId());
        order.setBloodGroup(group);
        order.setProductType(ProductType.RED_CELLS);
        order.setQuantity(quantity);
        order.setUrgency(Urgency.URGENT);
        order.setStatus(OrderStatus.PENDING);
        order.setCreatedAt(Instant.now());
        order.setUpdatedAt(Instant.now());
        return orders.save(order);
    }
}
