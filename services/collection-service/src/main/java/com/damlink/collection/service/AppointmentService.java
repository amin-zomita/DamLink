package com.damlink.collection.service;

import com.damlink.collection.dto.AppointmentResponse;
import com.damlink.collection.dto.CreateAppointmentRequest;
import com.damlink.collection.dto.UpdateAppointmentStatusRequest;
import com.damlink.collection.entity.Appointment;
import com.damlink.collection.entity.Slot;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.exception.BusinessConflictException;
import com.damlink.collection.exception.ForbiddenOperationException;
import com.damlink.collection.exception.ResourceNotFoundException;
import com.damlink.collection.feign.DonorClient;
import com.damlink.collection.feign.DonorEligibilityResponse;
import com.damlink.collection.repository.AppointmentRepository;
import com.damlink.collection.repository.SlotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final SlotRepository slotRepository;
    private final DonorClient donorClient;

    @Transactional
    public AppointmentResponse bookAppointment(Long donorId, CreateAppointmentRequest request) {
        Slot slot = slotRepository.findById(request.slotId())
                .orElseThrow(() -> new ResourceNotFoundException("Créneau horaire introuvable : " + request.slotId()));

        if (slot.getBookedCount() >= slot.getCapacity()) {
            throw new BusinessConflictException("SLOT_FULL", "Ce créneau horaire n'a plus de places disponibles");
        }

        boolean hasActiveAppointment = appointmentRepository.existsByDonorIdAndStatusIn(
                donorId,
                List.of(AppointmentStatus.PENDING_VERIFICATION, AppointmentStatus.CONFIRMED)
        );
        if (hasActiveAppointment) {
            throw new BusinessConflictException("ACTIVE_APPOINTMENT_EXISTS", "Vous avez déjà un rendez-vous actif");
        }

        DonorEligibilityResponse eligibility = donorClient.checkEligibility(donorId);

        AppointmentStatus initialStatus;
        String statusReason = null;

        if (eligibility.serviceAvailable()) {
            if (!eligibility.eligible()) {
                String reason = eligibility.reason() != null
                        ? eligibility.reason()
                        : "Le donneur n'est pas éligible au don de sang";
                throw new BusinessConflictException("DONOR_NOT_ELIGIBLE", reason);
            }
            initialStatus = AppointmentStatus.CONFIRMED;
        } else {
            initialStatus = AppointmentStatus.PENDING_VERIFICATION;
            statusReason = eligibility.reason();
        }

        slot.setBookedCount(slot.getBookedCount() + 1);
        slotRepository.save(slot);

        Appointment appointment = Appointment.builder()
                .donorId(donorId)
                .slot(slot)
                .status(initialStatus)
                .statusReason(statusReason)
                .build();

        return toResponse(appointmentRepository.save(appointment));
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getMyAppointments(Long donorId) {
        return appointmentRepository.findByDonorIdOrderByCreatedAtDesc(donorId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AppointmentResponse getAppointmentById(Long id, Long currentDonorId, boolean isStaff) {
        Appointment appointment = appointmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rendez-vous introuvable : " + id));

        if (!isStaff && !appointment.getDonorId().equals(currentDonorId)) {
            throw new ForbiddenOperationException("Vous n'êtes pas autorisé à consulter ce rendez-vous");
        }

        return toResponse(appointment);
    }

    @Transactional
    public AppointmentResponse updateStatus(
            Long id,
            UpdateAppointmentStatusRequest request,
            Long currentDonorId,
            boolean isCollectionAgent
    ) {
        Appointment appointment = appointmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rendez-vous introuvable : " + id));

        AppointmentStatus currentStatus = appointment.getStatus();
        AppointmentStatus targetStatus = request.status();

        if (targetStatus != AppointmentStatus.CONFIRMED
                && targetStatus != AppointmentStatus.CANCELLED
                && targetStatus != AppointmentStatus.NO_SHOW) {
            throw new IllegalArgumentException("Statut cible non autorisé : " + targetStatus);
        }

        if (currentStatus == AppointmentStatus.COMPLETED
                || currentStatus == AppointmentStatus.CANCELLED
                || currentStatus == AppointmentStatus.NO_SHOW) {
            throw new BusinessConflictException(
                    "INVALID_STATUS_TRANSITION",
                    "Impossible de modifier un rendez-vous au statut " + currentStatus
            );
        }

        if (!isCollectionAgent) {
            if (!appointment.getDonorId().equals(currentDonorId)) {
                throw new ForbiddenOperationException("Vous ne pouvez modifier que vos propres rendez-vous");
            }
            if (targetStatus != AppointmentStatus.CANCELLED) {
                throw new ForbiddenOperationException("Un donneur peut uniquement annuler son rendez-vous");
            }
        }

        if (targetStatus == AppointmentStatus.CANCELLED) {
            Slot slot = appointment.getSlot();
            slot.setBookedCount(Math.max(0, slot.getBookedCount() - 1));
            slotRepository.save(slot);
        }

        appointment.setStatus(targetStatus);
        if (request.statusReason() != null && !request.statusReason().isBlank()) {
            appointment.setStatusReason(request.statusReason());
        }

        return toResponse(appointmentRepository.save(appointment));
    }

    private AppointmentResponse toResponse(Appointment appointment) {
        Slot slot = appointment.getSlot();
        return new AppointmentResponse(
                appointment.getId(),
                appointment.getDonorId(),
                slot.getId(),
                slot.getSite().getId(),
                slot.getSite().getName(),
                slot.getSlotDate(),
                slot.getStartTime(),
                slot.getEndTime(),
                appointment.getStatus(),
                appointment.getStatusReason(),
                appointment.getCreatedAt(),
                appointment.getUpdatedAt()
        );
    }
}