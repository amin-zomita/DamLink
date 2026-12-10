package com.damlink.geo.repository;

import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.EmergencyAlert;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmergencyAlertRepository extends JpaRepository<EmergencyAlert, Long> {

    /** Anti-doublon de stock.level.critical : une alerte OPEN existe-t-elle pour ce couple ? */
    boolean existsByCenterIdAndBloodGroupAndStatus(Long centerId, BloodGroup bloodGroup, AlertStatus status);

    Page<EmergencyAlert> findByStatus(AlertStatus status, Pageable pageable);
}
