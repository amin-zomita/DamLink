package com.damlink.stock.concurrency;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.dto.OrderStatusUpdateRequest;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.HospitalOrderRepository;
import com.damlink.stock.repository.OrderLineRepository;
import com.damlink.stock.service.OrderService;
import com.damlink.stock.service.StockLevelMonitor;
import com.damlink.stock.support.DbFixture;
import com.damlink.stock.support.ServiceIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrence réelle sur H2 (deux threads, deux transactions), sans sleep : les deux barrières
 * contre la double réservation (contrat §2) fonctionnent.
 */
@ServiceIntegrationTest
class ConcurrentReservationTest {

    @Autowired
    private ApplicationContext context;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private BloodUnitRepository unitRepository;
    @Autowired
    private HospitalOrderRepository orderRepository;
    @Autowired
    private OrderLineRepository orderLineRepository;
    @Autowired
    private OrderService orderService;
    @Autowired
    private StockLevelMonitor stockLevelMonitor;

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private DbFixture db;
    private StorageCenter center;

    @BeforeEach
    void setUp() {
        db = new DbFixture(context);
        db.clear();
        center = db.center("CNTS-TUNIS", true);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    /**
     * (a) Verrou optimiste : deux transactions lisent la même unité (version 0), se rejoignent sur une
     * barrière, puis la passent RESERVED avec flush : exactement une ObjectOptimisticLockingFailureException.
     */
    @Test
    void sameUnitUpdatedByTwoTransactions_exactlyOneOptimisticLockFailure() throws Exception {
        Long unitId = db.available(center, BloodGroup.O_NEG, 10).getId();
        CyclicBarrier barrier = new CyclicBarrier(2);
        Callable<Void> reserve = () -> {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                BloodUnit unit = unitRepository.findById(unitId).orElseThrow();
                await(barrier);
                unit.setStatus(UnitStatus.RESERVED);
                unitRepository.saveAndFlush(unit);
            });
            return null;
        };

        List<Throwable> failures = run(List.of(reserve, reserve));

        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).isInstanceOf(ObjectOptimisticLockingFailureException.class);
        BloodUnit reloaded = unitRepository.findById(unitId).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(UnitStatus.RESERVED);
        assertThat(reloaded.getVersion()).isEqualTo(1L);
    }

    /**
     * (b) Deux commandes de 1 pour la dernière unité, réservées en même temps par deux threads :
     * une seule réussit, l'unité est dans une seule OrderLine, l'autre commande reste PENDING.
     */
    @Test
    void twoOrdersForTheLastUnit_onlyOneReservationSucceeds() throws Exception {
        BloodUnit last = db.available(center, BloodGroup.O_NEG, 10);
        HospitalOrder first = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        HospitalOrder second = db.pendingOrder(center, 2, BloodGroup.O_NEG, 1);
        stockLevelMonitor.initialize();
        CountDownLatch start = new CountDownLatch(1);

        List<Throwable> failures = run(List.of(reserveAsStockManager(first.getId(), start),
                reserveAsStockManager(second.getId(), start)), start);

        assertThat(failures).hasSize(1);
        // Perdant : verrou optimiste, unicité order_line.unit_id ou FEFO vide selon l'entrelacement ; toujours un 409
        assertThat(failures.get(0)).isInstanceOfAny(ObjectOptimisticLockingFailureException.class,
                DataIntegrityViolationException.class, BusinessRuleException.class);
        assertThat(orderLineRepository.countByUnitId(last.getId())).isEqualTo(1);
        assertThat(unitRepository.findById(last.getId()).orElseThrow().getStatus()).isEqualTo(UnitStatus.RESERVED);
        List<OrderStatus> statuses = List.of(orderRepository.findById(first.getId()).orElseThrow().getStatus(),
                orderRepository.findById(second.getId()).orElseThrow().getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(OrderStatus.RESERVED, OrderStatus.PENDING);
    }

    private Callable<Void> reserveAsStockManager(Long orderId, CountDownLatch start) {
        return () -> {
            Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").subject("stock-sub").build();
            SecurityContextHolder.getContext().setAuthentication(
                    new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_STOCK_MANAGER"))));
            try {
                start.await();
                orderService.changeStatus(orderId, new OrderStatusUpdateRequest(OrderStatus.RESERVED, null));
                return null;
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
    }

    private List<Throwable> run(List<Callable<Void>> tasks) throws Exception {
        return run(tasks, null);
    }

    /** Lance les tâches en parallèle (le latch éventuel les libère ensemble) et rend les échecs. */
    private List<Throwable> run(List<Callable<Void>> tasks, CountDownLatch start) throws Exception {
        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> task : tasks) {
            futures.add(executor.submit(task));
        }
        if (start != null) {
            start.countDown();
        }
        List<Throwable> failures = new ArrayList<>();
        for (Future<Void> future : futures) {
            try {
                future.get(30, TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException ex) {
                failures.add(ex.getCause());
            }
        }
        return failures;
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception ex) {
            throw new IllegalStateException("Barriere non atteinte", ex);
        }
    }
}
