package com.damlink.stock.repository;

import com.damlink.stock.domain.StockMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    /** Historique d'une unité, du plus ancien au plus récent. */
    List<StockMovement> findByUnitCodeOrderByOccurredAtAscIdAsc(String unitCode);
}
