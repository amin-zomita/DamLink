package com.damlink.collection.repository;

import com.damlink.collection.entity.Appointment;
import com.damlink.collection.enums.AppointmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    List<Appointment> findByDonorIdOrderByCreatedAtDesc(Long donorId);

    boolean existsByDonorIdAndStatusIn(Long donorId, Collection<AppointmentStatus> statuses);
}