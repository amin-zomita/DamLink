package com.damlink.stock.repository;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.StockLevelAlertState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StockLevelAlertStateRepository extends JpaRepository<StockLevelAlertState, Long> {

    Optional<StockLevelAlertState> findByCenterIdAndBloodGroup(Long centerId, BloodGroup bloodGroup);
}
