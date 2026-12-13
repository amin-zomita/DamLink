package com.damlink.donor.repository;

import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Donor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface DonorRepository extends JpaRepository<Donor, Long> {

    boolean existsByCin(String cin);

    boolean existsByEmail(String email);

    Optional<Donor> findByKeycloakUserId(String keycloakUserId);

    Optional<Donor> findByKeycloakUsername(String keycloakUsername);

    boolean existsByKeycloakUsername(String keycloakUsername);

    @Query("""
            select d from Donor d
            where (:bloodGroup is null or d.bloodGroup = :bloodGroup)
              and (:city is null or lower(d.city) = lower(:city))
            """)
    Page<Donor> search(@Param("bloodGroup") BloodGroup bloodGroup,
                       @Param("city") String city,
                       Pageable pageable);
}