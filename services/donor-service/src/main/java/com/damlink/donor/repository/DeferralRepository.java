package com.damlink.donor.repository;

import com.damlink.donor.domain.Deferral;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface DeferralRepository extends JpaRepository<Deferral, Long> {

    List<Deferral> findByDonorId(Long donorId);

    boolean existsByDonorIdAndPermanentTrue(Long donorId);

    boolean existsByDonorIdAndPermanentFalseAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            Long donorId, LocalDate today1, LocalDate today2);
}