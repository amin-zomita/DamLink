package com.damlink.stock.service;

import com.damlink.stock.config.StockProperties;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.OrderLine;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.domain.Urgency;
import com.damlink.stock.dto.CreateOrderRequest;
import com.damlink.stock.dto.OrderResponse;
import com.damlink.stock.dto.OrderStatusUpdateRequest;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.ErrorCodes;
import com.damlink.stock.exception.ForbiddenOperationException;
import com.damlink.stock.exception.InvalidRequestException;
import com.damlink.stock.exception.ResourceNotFoundException;
import com.damlink.stock.mapper.OrderMapper;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.HospitalOrderRepository;
import com.damlink.stock.repository.OrderLineRepository;
import com.damlink.stock.repository.StorageCenterRepository;
import com.damlink.stock.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Règles métier des commandes (contrat §1.3, §4, §5) : création, réservation FEFO tout ou rien,
 * délivrance, libération (annulation, rejet, retour en préparation).
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final String STOCK_MANAGER = "STOCK_MANAGER";

    private final HospitalOrderRepository orderRepository;
    private final OrderLineRepository orderLineRepository;
    private final BloodUnitRepository unitRepository;
    private final StorageCenterRepository centerRepository;
    private final OrderStatusPolicy orderStatusPolicy;
    private final MovementRecorder movementRecorder;
    private final StockLevelMonitor stockLevelMonitor;
    private final HospitalVerifier hospitalVerifier;
    private final StockProperties properties;
    private final StockClock stockClock;
    private final CurrentUser currentUser;
    private final TransactionTemplate transactionTemplate;

    public OrderService(HospitalOrderRepository orderRepository, OrderLineRepository orderLineRepository,
                        BloodUnitRepository unitRepository, StorageCenterRepository centerRepository,
                        OrderStatusPolicy orderStatusPolicy, MovementRecorder movementRecorder,
                        StockLevelMonitor stockLevelMonitor, HospitalVerifier hospitalVerifier,
                        StockProperties properties, StockClock stockClock, CurrentUser currentUser,
                        TransactionTemplate transactionTemplate) {
        this.orderRepository = orderRepository;
        this.orderLineRepository = orderLineRepository;
        this.unitRepository = unitRepository;
        this.centerRepository = centerRepository;
        this.orderStatusPolicy = orderStatusPolicy;
        this.movementRecorder = movementRecorder;
        this.stockLevelMonitor = stockLevelMonitor;
        this.hospitalVerifier = hospitalVerifier;
        this.properties = properties;
        this.stockClock = stockClock;
        this.currentUser = currentUser;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * POST /orders : hospitalId et createdBy viennent du jeton, jamais du corps. L'hôpital est vérifié
     * AVANT la transaction (contrat §8 : pas de connexion MySQL gardée pendant un appel réseau), d'où
     * le TransactionTemplate au lieu de @Transactional. Contrôle de stock indicatif, sans réservation.
     */
    public OrderResponse create(CreateOrderRequest request) {
        Long hospitalId = currentUser.requireHospitalId();
        String createdBy = currentUser.id();
        hospitalVerifier.verify(hospitalId);
        return transactionTemplate.execute(status -> createInTransaction(request, hospitalId, createdBy));
    }

    private OrderResponse createInTransaction(CreateOrderRequest request, Long hospitalId, String createdBy) {
        Long centerId = request.centerId() != null ? request.centerId() : properties.getDefaultCenterId();
        StorageCenter center = centerRepository.findById(centerId)
                .filter(StorageCenter::isActive)
                .orElseThrow(() -> new InvalidRequestException("centerId",
                        "Centre de stockage " + centerId + " inconnu ou inactif"));
        long available = unitRepository.countAvailableForProduct(center.getId(), request.bloodGroup(),
                request.productType(), stockClock.today());
        if (available < request.quantity()) {
            throw insufficientStock(available, request.quantity(), request.bloodGroup(), request.productType().name(),
                    center.getCode());
        }
        Instant now = stockClock.now();
        HospitalOrder order = new HospitalOrder();
        order.setHospitalId(hospitalId);
        order.setCreatedBy(createdBy);
        order.setCenterId(center.getId());
        order.setBloodGroup(request.bloodGroup());
        order.setProductType(request.productType());
        order.setQuantity(request.quantity());
        order.setUrgency(request.urgency());
        order.setNote(request.note());
        order.setStatus(OrderStatus.PENDING);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        orderRepository.save(order);
        log.info("Commande {} creee : hopital {}, {} x {} {}, {}", order.getId(), hospitalId, order.getQuantity(),
                order.getBloodGroup(), order.getProductType(), order.getUrgency());
        return OrderMapper.toResponse(order, List.of());
    }

    /** GET /orders : HOSPITAL ne voit que ses commandes (filtre hospitalId remplacé par son claim). */
    @Transactional(readOnly = true)
    public Page<OrderResponse> search(OrderStatus status, Long hospitalId, BloodGroup bloodGroup, Urgency urgency,
                                      Pageable pageable) {
        SortPolicy.check(pageable.getSort(), SortPolicy.ORDER_PROPERTIES);
        Long effectiveHospitalId = currentUser.hasRole(STOCK_MANAGER) ? hospitalId : currentUser.requireHospitalId();
        Page<HospitalOrder> page = orderRepository.search(status, effectiveHospitalId, bloodGroup, urgency, pageable);
        Map<Long, List<OrderLine>> lines = page.isEmpty() ? Map.of()
                : orderLineRepository.findByOrderIdsWithUnit(page.map(HospitalOrder::getId).getContent()).stream()
                        .collect(Collectors.groupingBy(l -> l.getOrder().getId()));
        return page.map(o -> OrderMapper.toResponse(o, lines.getOrDefault(o.getId(), List.of())));
    }

    /** GET /orders/{id} : HOSPITAL propriétaire seulement. */
    @Transactional(readOnly = true)
    public OrderResponse get(Long id) {
        HospitalOrder order = findOrder(id);
        if (!currentUser.hasRole(STOCK_MANAGER)) {
            checkOwner(order);
        }
        return toResponse(order);
    }

    /**
     * PATCH /orders/{id}/status (contrat §1.3). Ordre des contrôles : HOSPITAL propriétaire et cible
     * CANCELLED (403) ; transition existante (409) ; STOCK_MANAGER vers CANCELLED (409
     * INVALID_STATUS_TRANSITION) ; motif obligatoire (400). Puis effet sur les unités, dans la même transaction.
     */
    @Transactional
    public OrderResponse changeStatus(Long id, OrderStatusUpdateRequest request) {
        HospitalOrder order = findOrder(id);
        OrderStatus from = order.getStatus();
        OrderStatus to = request.status();
        boolean manager = currentUser.hasRole(STOCK_MANAGER);
        if (!manager) {
            checkOwner(order);
            if (to != OrderStatus.CANCELLED) {
                throw new ForbiddenOperationException("Un hôpital ne peut qu'annuler sa commande (cible CANCELLED)");
            }
        }
        OrderStatusPolicy.Rule rule = orderStatusPolicy.ruleFor(from, to);
        if (manager && rule.actor() == OrderStatusPolicy.Actor.HOSPITAL_OWNER) {
            // Transition absente de l'automate du gestionnaire (contrat §1.3 : CANCELLED = hôpital propriétaire seulement)
            throw new BusinessRuleException(ErrorCodes.INVALID_STATUS_TRANSITION,
                    "Transition interdite au gestionnaire : " + from + " -> " + to
                            + " (seul l'hôpital propriétaire annule ; utiliser REJECTED avec un motif)");
        }
        String reason = request.reason() == null || request.reason().isBlank() ? null : request.reason().trim();
        if (rule.reasonRequired() && reason == null) {
            throw new InvalidRequestException("reason", "Motif obligatoire pour la transition " + from + " -> " + to);
        }

        switch (to) {
            case RESERVED -> reserve(order, reason);
            case DELIVERED -> deliver(order, reason);
            case PENDING, REJECTED, CANCELLED -> {
                if (from == OrderStatus.RESERVED) {
                    release(order, reason);
                }
            }
        }
        order.setStatus(to);
        order.setStatusReason(reason);
        order.setUpdatedAt(stockClock.now());
        orderRepository.saveAndFlush(order);
        log.info("Commande {} : {} -> {}", order.getId(), from, to);
        return toResponse(order);
    }

    /**
     * Réservation FEFO tout ou rien : quantity unités AVAILABLE non périmées du centre, du groupe et du
     * type, par péremption croissante puis id. Moins que quantity : 409 INSUFFICIENT_STOCK, rien n'est
     * modifié. saveAndFlush fait remonter ici les conflits (@Version, unicité order_line.unit_id).
     */
    private void reserve(HospitalOrder order, String reason) {
        List<BloodUnit> units = unitRepository.findFefoCandidates(order.getCenterId(), order.getBloodGroup(),
                order.getProductType(), stockClock.today(), order.getQuantity());
        if (units.size() < order.getQuantity()) {
            throw insufficientStock(units.size(), order.getQuantity(), order.getBloodGroup(),
                    order.getProductType().name(), "centre " + order.getCenterId());
        }
        Instant now = stockClock.now();
        for (BloodUnit unit : units) {
            movementRecorder.transition(unit, UnitStatus.RESERVED, order.getId(), reason);
            unitRepository.saveAndFlush(unit);
            orderLineRepository.saveAndFlush(new OrderLine(order, unit, now));
        }
        order.setReservedAt(now);
        stockLevelMonitor.check(units.get(0).getCenter(), order.getBloodGroup());
    }

    /**
     * Délivrance : chaque unité doit être RESERVED et non périmée, sinon 409 UNIT_NOT_DELIVERABLE avec
     * la liste des codes, et rien n'est modifié. Les lignes sont gardées (traçabilité).
     */
    private void deliver(HospitalOrder order, String reason) {
        List<OrderLine> lines = orderLineRepository.findByOrderIdWithUnit(order.getId());
        List<String> blocked = lines.stream()
                .map(OrderLine::getUnit)
                .filter(u -> u.getStatus() != UnitStatus.RESERVED || stockClock.isExpired(u.getExpiryDate()))
                .map(BloodUnit::getCode)
                .toList();
        if (!blocked.isEmpty()) {
            throw new BusinessRuleException(ErrorCodes.UNIT_NOT_DELIVERABLE,
                    "Unités non délivrables (périmées, en quarantaine ou plus réservées) : " + String.join(", ", blocked));
        }
        for (OrderLine line : lines) {
            BloodUnit unit = line.getUnit();
            movementRecorder.transition(unit, UnitStatus.DELIVERED, order.getId(), reason);
            unit.setDeliveredToHospitalId(order.getHospitalId());
            unitRepository.saveAndFlush(unit);
        }
        order.setDeliveredAt(stockClock.now());
    }

    /**
     * Libération (annulation, rejet, retour en préparation) : unités RESERVED -> AVAILABLE (RELEASE),
     * unités QUARANTINED / EXPIRED / DESTROYED gardent leur statut ; lignes supprimées.
     */
    private void release(HospitalOrder order, String reason) {
        List<OrderLine> lines = orderLineRepository.findByOrderIdWithUnit(order.getId());
        for (OrderLine line : lines) {
            BloodUnit unit = line.getUnit();
            if (unit.getStatus() == UnitStatus.RESERVED) {
                movementRecorder.transition(unit, UnitStatus.AVAILABLE, order.getId(), reason);
                unitRepository.saveAndFlush(unit);
            }
        }
        orderLineRepository.deleteAll(lines);
        orderLineRepository.flush();
        order.setReservedAt(null);
        stockLevelMonitor.check(order.getCenterId(), order.getBloodGroup());
    }

    private void checkOwner(HospitalOrder order) {
        Long hospitalId = currentUser.requireHospitalId();
        if (!hospitalId.equals(order.getHospitalId())) {
            throw new ForbiddenOperationException("La commande " + order.getId() + " appartient à un autre hôpital");
        }
    }

    private HospitalOrder findOrder(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Commande " + id + " introuvable"));
    }

    private OrderResponse toResponse(HospitalOrder order) {
        return OrderMapper.toResponse(order, orderLineRepository.findByOrderIdWithUnit(order.getId()));
    }

    private static BusinessRuleException insufficientStock(long available, int requested, BloodGroup bloodGroup,
                                                           String productType, String where) {
        return new BusinessRuleException(ErrorCodes.INSUFFICIENT_STOCK,
                "Stock insuffisant : " + available + " unité(s) disponible(s) pour " + requested + " demandée(s) ("
                        + bloodGroup + " " + productType + ", " + where + ")");
    }
}
