package com.damlink.collection.repository;

import com.damlink.collection.entity.Donation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DonationRepository extends JpaRepository<Donation, Long> {

    boolean existsByAppointmentId(Long appointmentId);
}