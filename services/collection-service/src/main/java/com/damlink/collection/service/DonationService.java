package com.damlink.collection.service;

import com.damlink.collection.dto.CreateDonationRequest;
import com.damlink.collection.dto.DonationResponse;
import com.damlink.collection.entity.Appointment;
import com.damlink.collection.entity.Donation;
import com.damlink.collection.entity.Slot;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.exception.BusinessConflictException;
import com.damlink.collection.exception.ResourceNotFoundException;
import com.damlink.collection.messaging.CollectionEventPublisher;
import com.damlink.collection.repository.AppointmentRepository;
import com.damlink.collection.repository.DonationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class DonationService {

    private final DonationRepository donationRepository;
    private final AppointmentRepository appointmentRepository;
    private final CollectionEventPublisher eventPublisher;
    private final BagCodeGenerator bagCodeGenerator;

    @Transactional
    public DonationResponse recordDonation(CreateDonationRequest request) {
        Appointment appointment = appointmentRepository.findById(request.appointmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Rendez-vous introuvable : " + request.appointmentId()));

        if (appointment.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new BusinessConflictException(
                    "APPOINTMENT_NOT_CONFIRMED",
                    "Le rendez-vous doit être au statut CONFIRMED pour enregistrer un prélèvement"
            );
        }

        if (donationRepository.existsByAppointmentId(appointment.getId())) {
            throw new BusinessConflictException(
                    "DONATION_ALREADY_RECORDED",
                    "Un prélèvement a déjà été enregistré pour ce rendez-vous"
            );
        }

        Slot slot = appointment.getSlot();
        Instant collectedAt = Instant.now();

        Donation donation = Donation.builder()
                .bagCode(bagCodeGenerator.next(collectedAt))
                .appointment(appointment)
                .donorId(appointment.getDonorId())
                .siteId(slot.getSite().getId())
                .campaignId(slot.getCampaign() != null ? slot.getCampaign().getId() : null)
                .bloodGroup(request.bloodGroup())
                .volumeMl(request.volumeMl())
                .collectedAt(collectedAt)
                .build();

        Donation saved = donationRepository.save(donation);

        appointment.setStatus(AppointmentStatus.COMPLETED);
        appointmentRepository.save(appointment);

        eventPublisher.publishDonationCollected(saved);

        return toResponse(saved);
    }

    private DonationResponse toResponse(Donation donation) {
        return new DonationResponse(
                donation.getId(),
                donation.getBagCode(),
                donation.getAppointment().getId(),
                donation.getDonorId(),
                donation.getSiteId(),
                donation.getCampaignId(),
                donation.getBloodGroup(),
                donation.getVolumeMl(),
                donation.getCollectedAt()
        );
    }
}