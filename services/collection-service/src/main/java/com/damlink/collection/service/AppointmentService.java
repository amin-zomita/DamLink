package com.damlink.collection.service;

import com.damlink.collection.dto.AppointmentResponse;
import com.damlink.collection.dto.CreateAppointmentRequest;
import com.damlink.collection.dto.UpdateAppointmentStatusRequest;
import com.damlink.collection.entity.Appointment;
import com.damlink.collection.entity.Slot;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.exception.BusinessConflictException;
import com.damlink.collection.exception.DonorServiceUnavailableException;
import com.damlink.collection.exception.ForbiddenOperationException;
import com.damlink.collection.exception.ResourceNotFoundException;
import com.damlink.collection.feign.DonorClient;
import com.damlink.collection.feign.DonorEligibilityResponse;
import com.damlink.collection.repository.AppointmentRepository;
import com.damlink.collection.repository.SlotRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentService {

    static final String PENDING_VERIFICATION_REASON =
            "Service donneurs injoignable : éligibilité à vérifier à l'accueil";

    private final AppointmentRepository appointmentRepository;
    private final SlotRepository slotRepository;
    private final DonorClient donorClient;

    @Transactional
    public AppointmentResponse bookAppointment(String donorSubject, CreateAppointmentRequest request) {
        Slot slot = slotRepository.findById(request.slotId())
                .orElseThrow(() -> new ResourceNotFoundException("Créneau horaire introuvable : " + request.slotId()));

        if (slot.getBookedCount() >= slot.getCapacity()) {
            throw new BusinessConflictException("SLOT_FULL", "Ce créneau horaire n'a plus de places disponibles");
        }

        boolean hasActiveAppointment = appointmentRepository.existsByDonorSubjectAndStatusIn(
                donorSubject,
                List.of(AppointmentStatus.PENDING_VERIFICATION, AppointmentStatus.CONFIRMED)
        );
        if (hasActiveAppointment) {
            throw new BusinessConflictException("ACTIVE_APPOINTMENT_EXISTS", "Vous avez déjà un rendez-vous actif");
        }

        // Le donorId vient toujours de MS1 (contrat §2.1) ; toute réponse 4xx remonte telle quelle
        Long donorId;
        AppointmentStatus initialStatus;
        String statusReason = null;
        try {
            DonorEligibilityResponse eligibility = donorClient.checkMyEligibility();
            if (!eligibility.eligible()) {
                String reason = eligibility.reason() != null
                        ? eligibility.reason()
                        : "Le donneur n'est pas éligible au don de sang";
                throw new BusinessConflictException("DONOR_NOT_ELIGIBLE", reason);
            }
            donorId = eligibility.donorId();
            initialStatus = AppointmentStatus.CONFIRMED;
        } catch (DonorServiceUnavailableException ex) {
            log.warn("Éligibilité non vérifiée, rendez-vous créé en PENDING_VERIFICATION : {}", ex.getMessage());
            donorId = null;
            initialStatus = AppointmentStatus.PENDING_VERIFICATION;
            statusReason = PENDING_VERIFICATION_REASON;
        }

        slot.setBookedCount(slot.getBookedCount() + 1);
        slotRepository.save(slot);

        Appointment appointment = Appointment.builder()
                .donorId(donorId)
                .donorSubject(donorSubject)
                .slot(slot)
                .status(initialStatus)
                .statusReason(statusReason)
                .build();

        return toResponse(appointmentRepository.save(appointment));
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getMyAppointments(String donorSubject) {
        return appointmentRepository.findByDonorSubjectOrderByCreatedAtDesc(donorSubject).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AppointmentResponse getAppointmentById(Long id, String donorSubject, boolean isStaff) {
        Appointment appointment = appointmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rendez-vous introuvable : " + id));

        if (!isStaff && !isOwner(appointment, donorSubject)) {
            throw new ForbiddenOperationException("Vous n'êtes pas autorisé à consulter ce rendez-vous");
        }

        return toResponse(appointment);
    }

    @Transactional
    public AppointmentResponse updateStatus(
            Long id,
            UpdateAppointmentStatusRequest request,
            String donorSubject,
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
            if (!isOwner(appointment, donorSubject)) {
                throw new ForbiddenOperationException("Vous ne pouvez modifier que vos propres rendez-vous");
            }
            if (targetStatus != AppointmentStatus.CANCELLED) {
                throw new ForbiddenOperationException("Un donneur peut uniquement annuler son rendez-vous");
            }
        }

        // Un rendez-vous sans donorId (MS1 injoignable à la réservation) ne peut pas être confirmé
        if (targetStatus == AppointmentStatus.CONFIRMED && appointment.getDonorId() == null) {
            throw new BusinessConflictException(
                    "DONOR_ID_UNRESOLVED",
                    "Identifiant donneur non résolu : le donneur doit annuler et reprendre rendez-vous"
            );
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

        // saveAndFlush : @PreUpdate est appliqué avant la réponse, qui contient l'updatedAt à jour
        return toResponse(appointmentRepository.saveAndFlush(appointment));
    }

    private boolean isOwner(Appointment appointment, String donorSubject) {
        return donorSubject != null && donorSubject.equals(appointment.getDonorSubject());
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