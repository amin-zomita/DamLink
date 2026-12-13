package com.damlink.stock.support;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.OrderLine;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.domain.Urgency;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** Objets de test (tests unitaires) : horloge fixe du 2026-12-10 10:00 UTC (11:00 à Tunis). */
public final class Fixtures {

    public static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    public static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    private Fixtures() {
    }

    public static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    public static StorageCenter center(long id) {
        StorageCenter center = new StorageCenter();
        center.setId(id);
        center.setCode(id == 1 ? "CNTS-TUNIS" : "CENTER-" + id);
        center.setName(id == 1 ? "CNTS Tunis" : "Centre " + id);
        center.setCity("Tunis");
        center.setLatitude(36.8065);
        center.setLongitude(10.1815);
        center.setActive(true);
        return center;
    }

    public static BloodUnit unit(long id, StorageCenter center, BloodGroup group, UnitStatus status, LocalDate expiry) {
        BloodUnit unit = new BloodUnit();
        unit.setId(id);
        unit.setCode(String.format("DL-2026-%06d", id));
        unit.setDonationId(9000 + id);
        unit.setBloodGroup(group);
        unit.setProductType(ProductType.RED_CELLS);
        unit.setCollectedAt(NOW.minusSeconds(86_400L * 10));
        unit.setQualifiedAt(NOW.minusSeconds(86_400L * 9));
        unit.setExpiryDate(expiry);
        unit.setStatus(status);
        unit.setCenter(center);
        unit.setCreatedAt(NOW);
        unit.setUpdatedAt(NOW);
        return unit;
    }

    public static HospitalOrder order(long id, long hospitalId, OrderStatus status, BloodGroup group, int quantity) {
        HospitalOrder order = new HospitalOrder();
        order.setId(id);
        order.setHospitalId(hospitalId);
        order.setCreatedBy("hospital-sub");
        order.setCenterId(1L);
        order.setBloodGroup(group);
        order.setProductType(ProductType.RED_CELLS);
        order.setQuantity(quantity);
        order.setUrgency(Urgency.URGENT);
        order.setStatus(status);
        order.setCreatedAt(NOW);
        order.setUpdatedAt(NOW);
        return order;
    }

    public static OrderLine line(long id, HospitalOrder order, BloodUnit unit) {
        OrderLine line = new OrderLine(order, unit, NOW);
        line.setId(id);
        return line;
    }
}
