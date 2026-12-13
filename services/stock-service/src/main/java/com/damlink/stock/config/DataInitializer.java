package com.damlink.stock.config;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.OrderLine;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.domain.Urgency;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.HospitalOrderRepository;
import com.damlink.stock.repository.OrderLineRepository;
import com.damlink.stock.repository.StorageCenterRepository;
import com.damlink.stock.security.CurrentUser;
import com.damlink.stock.service.MovementRecorder;
import com.damlink.stock.service.StockClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Données de démonstration du contrat §10 (profil dev), insérées seulement si storage_center est
 * vide. Dates relatives au jour du démarrage ; un mouvement ENTRY (acteur system) par unité, puis
 * les mouvements des statuts de démonstration. L'état initial des seuils est calculé ensuite par
 * StockLevelMonitor.initialize() (ApplicationReadyEvent), sans notification.
 */
@Component
@Profile("dev")
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    private static final String SYSTEM = CurrentUser.SYSTEM;

    private final StorageCenterRepository centerRepository;
    private final BloodUnitRepository unitRepository;
    private final HospitalOrderRepository orderRepository;
    private final OrderLineRepository orderLineRepository;
    private final MovementRecorder movementRecorder;
    private final StockProperties properties;
    private final StockClock stockClock;

    public DataInitializer(StorageCenterRepository centerRepository, BloodUnitRepository unitRepository,
                           HospitalOrderRepository orderRepository, OrderLineRepository orderLineRepository,
                           MovementRecorder movementRecorder, StockProperties properties, StockClock stockClock) {
        this.centerRepository = centerRepository;
        this.unitRepository = unitRepository;
        this.orderRepository = orderRepository;
        this.orderLineRepository = orderLineRepository;
        this.movementRecorder = movementRecorder;
        this.properties = properties;
        this.stockClock = stockClock;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (centerRepository.count() > 0) {
            log.info("Donnees de demonstration deja presentes : aucune insertion");
            return;
        }
        StorageCenter tunis = center("CNTS-TUNIS", "CNTS Tunis", "Tunis", 36.8065, 10.1815);
        center("CRTS-SFAX", "CRTS Sfax", "Sfax", 34.7406, 10.7603);

        // 900001 : O_NEG en quarantaine
        BloodUnit u1 = unit(tunis, 900001, BloodGroup.O_NEG, ProductType.RED_CELLS, 20);
        movementRecorder.transition(u1, UnitStatus.QUARANTINED, null, "Hémolyse visible à l'inspection (démo)", SYSTEM);
        // 900002 : A_POS périmée (J-2)
        BloodUnit u2 = unit(tunis, 900002, BloodGroup.A_POS, ProductType.RED_CELLS, -2);
        movementRecorder.transition(u2, UnitStatus.EXPIRED, null, "Périmée le " + u2.getExpiryDate(), SYSTEM);
        // 900003 : O_POS délivrée à l'hôpital 1 par la commande 1
        BloodUnit u3 = unit(tunis, 900003, BloodGroup.O_POS, ProductType.RED_CELLS, 30);
        deliveredOrder(tunis, u3);
        // 900004-900014 : 11 O_NEG (seuil + 1), péremptions échelonnées de J+5 à J+40 (ordre FEFO visible)
        for (int i = 0; i <= 10; i++) {
            unit(tunis, 900004 + i, BloodGroup.O_NEG, ProductType.RED_CELLS, 5 + (i * 35) / 10);
        }
        series(tunis, 900015, 6, BloodGroup.A_NEG, ProductType.RED_CELLS, 10);   // seuil 5 + 1
        series(tunis, 900021, 4, BloodGroup.B_NEG, ProductType.RED_CELLS, 12);   // seuil 3 + 1
        series(tunis, 900025, 5, BloodGroup.AB_POS, ProductType.RED_CELLS, 14);  // seuil 5 + 1 (5 + 1 plasma)
        unit(tunis, 900030, BloodGroup.AB_POS, ProductType.PLASMA, 300);
        series(tunis, 900031, 3, BloodGroup.AB_NEG, ProductType.RED_CELLS, 16);  // seuil 2 + 1
        unit(tunis, 900034, BloodGroup.A_POS, ProductType.RED_CELLS, 25);        // sous le seuil
        unit(tunis, 900035, BloodGroup.A_POS, ProductType.PLASMA, 200);
        unit(tunis, 900036, BloodGroup.B_POS, ProductType.RED_CELLS, 18);        // sous le seuil
        unit(tunis, 900037, BloodGroup.B_POS, ProductType.PLATELETS, 3);
        series(tunis, 900038, 2, BloodGroup.O_POS, ProductType.RED_CELLS, 22);   // sous le seuil

        log.info("Donnees de demonstration inserees : 2 centres, {} unites, 1 commande", unitRepository.count());
    }

    private StorageCenter center(String code, String name, String city, double latitude, double longitude) {
        StorageCenter center = new StorageCenter();
        center.setCode(code);
        center.setName(name);
        center.setCity(city);
        center.setLatitude(latitude);
        center.setLongitude(longitude);
        center.setActive(true);
        return centerRepository.save(center);
    }

    private void series(StorageCenter center, int firstNumber, int count, BloodGroup group, ProductType type,
                        int firstExpiryOffset) {
        for (int i = 0; i < count; i++) {
            unit(center, firstNumber + i, group, type, firstExpiryOffset + 4 * i);
        }
    }

    /** Unité AVAILABLE + mouvement ENTRY ; collecte = péremption - durée de conservation, à 08:30 (Tunis). */
    private BloodUnit unit(StorageCenter center, int number, BloodGroup group, ProductType type, int expiryOffsetDays) {
        LocalDate today = stockClock.today();
        LocalDate expiry = today.plusDays(expiryOffsetDays);
        Instant collectedAt = expiry.minusDays(properties.shelfLifeDaysFor(type))
                .atTime(LocalTime.of(8, 30)).atZone(StockClock.ZONE).toInstant();
        Instant now = stockClock.now();
        if (collectedAt.isAfter(now.minus(Duration.ofDays(1)))) {
            collectedAt = now.minus(Duration.ofDays(1));
        }
        BloodUnit unit = new BloodUnit();
        unit.setCode("DL-2026-" + number);
        unit.setDonationId(9000L + (number - 900000));
        unit.setBloodGroup(group);
        unit.setProductType(type);
        unit.setCollectedAt(collectedAt);
        unit.setQualifiedAt(collectedAt.plus(Duration.ofHours(25)).isAfter(now) ? now : collectedAt.plus(Duration.ofHours(25)));
        unit.setExpiryDate(expiry);
        unit.setStatus(UnitStatus.AVAILABLE);
        unit.setCenter(center);
        unit.setCreatedAt(now);
        unit.setUpdatedAt(now);
        unitRepository.save(unit);
        movementRecorder.recordEntry(unit, SYSTEM);
        return unit;
    }

    /** Commande 1 : hôpital 1, O_POS RED_CELLS x 1, NORMAL, DELIVERED, ligne vers 900003, createdBy "demo". */
    private void deliveredOrder(StorageCenter center, BloodUnit unit) {
        Instant now = stockClock.now();
        HospitalOrder order = new HospitalOrder();
        order.setHospitalId(1L);
        order.setCreatedBy("demo");
        order.setCenterId(center.getId());
        order.setBloodGroup(BloodGroup.O_POS);
        order.setProductType(ProductType.RED_CELLS);
        order.setQuantity(1);
        order.setUrgency(Urgency.NORMAL);
        order.setStatus(OrderStatus.DELIVERED);
        order.setNote("Commande de démonstration");
        order.setCreatedAt(now.minus(Duration.ofHours(3)));
        order.setReservedAt(now.minus(Duration.ofHours(2)));
        order.setDeliveredAt(now.minus(Duration.ofHours(1)));
        order.setUpdatedAt(now.minus(Duration.ofHours(1)));
        orderRepository.save(order);
        movementRecorder.transition(unit, UnitStatus.RESERVED, order.getId(), null, SYSTEM);
        orderLineRepository.save(new OrderLine(order, unit, order.getReservedAt()));
        movementRecorder.transition(unit, UnitStatus.DELIVERED, order.getId(), null, SYSTEM);
        unit.setDeliveredToHospitalId(1L);
    }
}
