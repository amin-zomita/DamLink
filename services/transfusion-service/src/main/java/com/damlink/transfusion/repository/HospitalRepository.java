package com.damlink.transfusion.repository;

import com.damlink.transfusion.entity.Hospital;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HospitalRepository extends JpaRepository<Hospital, Long> {
    boolean existsByNameIgnoreCase(String name);
}