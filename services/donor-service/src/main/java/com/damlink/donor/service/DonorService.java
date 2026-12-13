package com.damlink.donor.service;

import com.damlink.donor.config.DonorProperties;
import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Deferral;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.domain.DonorStatus;
import com.damlink.donor.dto.CreateDeferralRequest;
import com.damlink.donor.dto.CreateDonorRequest;
import com.damlink.donor.dto.DeferralResponse;
import com.damlink.donor.dto.DonorResponse;
import com.damlink.donor.dto.EligibilityResponse;
import com.damlink.donor.exception.BadRequestException;
import com.damlink.donor.exception.ConflictException;
import com.damlink.donor.exception.ForbiddenOperationException;
import com.damlink.donor.exception.ResourceNotFoundException;
import com.damlink.donor.mapper.DonorMapper;
import com.damlink.donor.repository.DeferralRepository;
import com.damlink.donor.repository.DonorRepository;
import com.damlink.donor.security.CurrentUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class DonorService {

    private final DonorRepository donorRepository;
    private final DeferralRepository deferralRepository;
    private final CurrentUser currentUser;
    private final int minDaysBetweenDonations;

    public DonorService(DonorRepository donorRepository,
                        DeferralRepository deferralRepository,
                        CurrentUser currentUser,
                        DonorProperties properties) {
        this.donorRepository = donorRepository;
        this.deferralRepository = deferralRepository;
        this.currentUser = currentUser;
        this.minDaysBetweenDonations = properties.minDaysBetweenDonations();
    }

    @Transactional
    public DonorResponse create(String keycloakUserId, CreateDonorRequest request) {
        if (donorRepository.findByKeycloakUserId(keycloakUserId).isPresent()) {
            throw new ConflictException("DONOR_ALREADY_REGISTERED", "Ce compte est déjà inscrit comme donneur");
        }
        if (donorRepository.existsByCin(request.cin())) {
            throw new ConflictException("CIN_ALREADY_EXISTS", "CIN déjà utilisé");
        }
        if (donorRepository.existsByEmail(request.email())) {
            throw new ConflictException("EMAIL_ALREADY_EXISTS", "E-mail déjà utilisé");
        }
        Donor donor = DonorMapper.toEntity(request);
        donor.setKeycloakUserId(keycloakUserId);
        donor.setStatus(DonorStatus.ELIGIBLE);
        return DonorMapper.toResponse(donorRepository.save(donor));
    }

    @Transactional(readOnly = true)
    public DonorResponse getMe(String keycloakUserId) {
        Donor donor = donorRepository.findByKeycloakUserId(keycloakUserId)
                .orElseThrow(() -> new ResourceNotFoundException("DONOR_NOT_FOUND", "Aucun donneur pour ce compte"));
        return DonorMapper.toResponse(donor);
    }

    @Transactional(readOnly = true)
    public Page<DonorResponse> search(BloodGroup bloodGroup, String city, Pageable pageable) {
        return donorRepository.search(bloodGroup, city, pageable).map(DonorMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public EligibilityResponse eligibility(Long donorId) {
        Donor donor = findDonor(donorId);
        boolean staff = currentUser.hasRole("COLLECTION_AGENT") || currentUser.hasRole("ADMIN");
        if (!staff && !currentUser.id().equals(donor.getKeycloakUserId())) {
            throw new ForbiddenOperationException("DONOR_NOT_OWNED", "Ce donneur n'est pas le vôtre");
        }
        return evaluate(donor);
    }

    @Transactional
    public DeferralResponse addDeferral(Long donorId, CreateDeferralRequest request) {
        Donor donor = findDonor(donorId);

        LocalDate start = request.startDate() != null ? request.startDate() : LocalDate.now();
        LocalDate end = request.permanent() ? null : request.endDate();
        if (!request.permanent() && end == null) {
            throw new BadRequestException("DEFERRAL_END_DATE_REQUIRED",
                    "endDate est obligatoire pour un ajournement non permanent");
        }
        if (end != null && end.isBefore(start)) {
            throw new BadRequestException("DEFERRAL_END_DATE_INVALID",
                    "endDate doit être postérieure à startDate");
        }

        Deferral deferral = new Deferral();
        deferral.setDonor(donor);
        deferral.setReason(request.reason());
        deferral.setStartDate(start);
        deferral.setEndDate(end);
        deferral.setPermanent(request.permanent());
        Deferral saved = deferralRepository.save(deferral);

        refreshStatus(donor);
        return DonorMapper.toResponse(saved);
    }

    @Transactional
    public DonorResponse update(Long id, CreateDonorRequest request) {
        Donor donor = findDonor(id);
        boolean staff = currentUser.hasRole("COLLECTION_AGENT") || currentUser.hasRole("ADMIN");
        if (!staff && !currentUser.id().equals(donor.getKeycloakUserId())) {
            throw new ForbiddenOperationException("DONOR_NOT_OWNED", "Ce donneur n'est pas le vôtre");
        }

        if (!request.cin().equals(donor.getCin()) && donorRepository.existsByCin(request.cin())) {
            throw new ConflictException("CIN_ALREADY_EXISTS", "CIN déjà utilisé");
        }
        if (!request.email().equals(donor.getEmail()) && donorRepository.existsByEmail(request.email())) {
            throw new ConflictException("EMAIL_ALREADY_EXISTS", "E-mail déjà utilisé");
        }

        donor.setFullName(request.fullName());
        donor.setEmail(request.email());
        donor.setCin(request.cin());
        donor.setBloodGroup(request.bloodGroup());
        donor.setCity(request.city());
        donor.setLatitude(request.latitude());
        donor.setLongitude(request.longitude());

        return DonorMapper.toResponse(donorRepository.save(donor));
    }

    @Transactional
    public void delete(Long id) {
        Donor donor = findDonor(id);
        boolean staff = currentUser.hasRole("COLLECTION_AGENT") || currentUser.hasRole("ADMIN");
        if (!staff && !currentUser.id().equals(donor.getKeycloakUserId())) {
            throw new ForbiddenOperationException("DONOR_NOT_OWNED", "Ce donneur n'est pas le vôtre");
        }
        donorRepository.delete(donor);
    }

    private Donor findDonor(Long id) {
        return donorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("DONOR_NOT_FOUND", "Donneur introuvable : " + id));
    }

    private EligibilityResponse evaluate(Donor donor) {
        LocalDate today = LocalDate.now();
        LocalDate next = donor.getNextEligibleDate();

        if (deferralRepository.existsByDonorIdAndPermanentTrue(donor.getId())) {
            return new EligibilityResponse(donor.getId(), false, "PERMANENT_DEFERRAL", null);
        }
        if (deferralRepository
                .existsByDonorIdAndPermanentFalseAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        donor.getId(), today, today)) {
            return new EligibilityResponse(donor.getId(), false, "ACTIVE_DEFERRAL", next);
        }
        if (next != null && today.isBefore(next)) {
            return new EligibilityResponse(donor.getId(), false, "MIN_DELAY_NOT_ELAPSED", next);
        }
        return new EligibilityResponse(donor.getId(), true, "OK", next);
    }

    private void refreshStatus(Donor donor) {
        EligibilityResponse result = evaluate(donor);
        if (result.eligible()) {
            donor.setStatus(DonorStatus.ELIGIBLE);
        } else if (result.reason().contains("DEFERRAL")) {
            donor.setStatus(DonorStatus.DEFERRED);
        } else {
            donor.setStatus(DonorStatus.NOT_ELIGIBLE);
        }
    }
}