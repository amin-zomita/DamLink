package com.damlink.transfusion.repository;

import com.damlink.transfusion.entity.Transfusion;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface TransfusionRepository extends JpaRepository<Transfusion, Long> {
    boolean existsByUnitCode(String unitCode);
    Optional<Transfusion> findByUnitCode(String unitCode);
    List<Transfusion> findByPatientIdOrderByTransfusedAtDesc(Long patientId);
}