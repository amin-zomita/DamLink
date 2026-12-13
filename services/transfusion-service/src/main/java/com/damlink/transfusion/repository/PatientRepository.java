package com.damlink.transfusion.repository;

import com.damlink.transfusion.entity.Patient;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientRepository extends JpaRepository<Patient, Long> {
    boolean existsByAnonymousCode(String anonymousCode);
}