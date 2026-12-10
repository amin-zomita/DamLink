package com.damlink.stock.repository;

import com.damlink.stock.domain.OrderLine;
import com.damlink.stock.domain.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface OrderLineRepository extends JpaRepository<OrderLine, Long> {

    @Query("select l from OrderLine l join fetch l.unit u join fetch u.center where l.order.id = :orderId order by l.id")
    List<OrderLine> findByOrderIdWithUnit(@Param("orderId") Long orderId);

    /** Lignes de plusieurs commandes en une requête (pages de commandes, sans N+1). */
    @Query("select l from OrderLine l join fetch l.unit where l.order.id in :orderIds order by l.id")
    List<OrderLine> findByOrderIdsWithUnit(@Param("orderIds") Collection<Long> orderIds);

    /** L'unité est-elle encore affectée à une commande au statut donné (levée de quarantaine) ? */
    boolean existsByUnitIdAndOrderStatus(Long unitId, OrderStatus status);

    long countByUnitId(Long unitId);
}
