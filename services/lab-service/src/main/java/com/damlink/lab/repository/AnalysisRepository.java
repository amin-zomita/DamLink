package com.damlink.lab.repository;

import com.damlink.lab.domain.Analysis;
import com.damlink.lab.domain.AnalysisStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AnalysisRepository extends JpaRepository<Analysis, Long> {

    Page<Analysis> findByStatus(AnalysisStatus status, Pageable pageable);

    Optional<Analysis> findByBagCode(String bagCode);

    boolean existsByBagCode(String bagCode);
}
