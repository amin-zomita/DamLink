package com.damlink.donor.repository;

import com.damlink.donor.domain.Deferral;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DeferralRepository extends JpaRepository<Deferral, Long> {

    List<Deferral> findByDonorId(Long donorId);

    boolean existsByDonorIdAndPermanentTrue(Long donorId);

    /** Fin la plus tardive des ajournements temporaires en cours à cette date ; vide s'il n'y en a pas. */
    @Query("""
            select max(f.endDate) from Deferral f
            where f.donor.id = :donorId and f.permanent = false
              and f.startDate <= :today and f.endDate >= :today
            """)
    Optional<LocalDate> findLatestActiveEndDate(@Param("donorId") Long donorId, @Param("today") LocalDate today);
}
