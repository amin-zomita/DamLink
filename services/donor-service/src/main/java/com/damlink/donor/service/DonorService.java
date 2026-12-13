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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

@Service
public class DonorService {

    private static final Logger log = LoggerFactory.getLogger(DonorService.class);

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
    public DonorResponse create(String keycloakUserId, String keycloakUsername, CreateDonorRequest request) {
        // Un compte Keycloak (sub ou login) ne peut être inscrit qu'une seule fois
        boolean subTaken = donorRepository.findByKeycloakUserId(keycloakUserId).isPresent();
        boolean usernameTaken = keycloakUsername != null && donorRepository.existsByKeycloakUsername(keycloakUsername);
        if (subTaken || usernameTaken) {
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
        donor.setKeycloakUsername(keycloakUsername);
        donor.setStatus(DonorStatus.ELIGIBLE);
        return DonorMapper.toResponse(donorRepository.save(donor));
    }

    // Transaction en écriture : le premier appel peut enregistrer le "sub" du donneur
    @Transactional
    public DonorResponse getMe() {
        return DonorMapper.toResponse(resolveCurrentDonor());
    }

    @Transactional
    public EligibilityResponse myEligibility() {
        return evaluate(resolveCurrentDonor());
    }

    @Transactional(readOnly = true)
    public Page<DonorResponse> search(BloodGroup bloodGroup, String city, Pageable pageable) {
        return donorRepository.search(bloodGroup, city, pageable).map(DonorMapper::toResponse);
    }

    @Transactional
    public EligibilityResponse eligibility(Long donorId) {
        Donor donor = findDonor(donorId);
        checkOwnership(donor);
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
        checkOwnership(donor);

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
        checkOwnership(donor);
        donorRepository.delete(donor);
    }

    /**
     * Donneur correspondant au jeton courant (contrat §2.1) : recherche par login Keycloak,
     * puis par "sub" ; enregistre le "sub" au premier appel ; 409 si un autre "sub" est déjà rattaché.
     * Appelée uniquement depuis des méthodes publiques transactionnelles en écriture.
     */
    private Donor resolveCurrentDonor() {
        String sub = currentUser.id();
        String username = currentUser.username();

        Optional<Donor> found = username != null
                ? donorRepository.findByKeycloakUsername(username)
                : Optional.empty();
        if (found.isEmpty()) {
            found = donorRepository.findByKeycloakUserId(sub);
        }
        Donor donor = found.orElseThrow(() ->
                new ResourceNotFoundException("DONOR_NOT_FOUND", "Aucun donneur pour ce compte"));

        String storedSub = donor.getKeycloakUserId();
        if (storedSub == null || storedSub.isBlank()) {
            // Le "sub" ne doit pas déjà appartenir à un autre profil (contrainte d'unicité)
            Long donorId = donor.getId();
            if (donorRepository.findByKeycloakUserId(sub).filter(o -> !o.getId().equals(donorId)).isPresent()) {
                throw new ConflictException("DONOR_IDENTITY_MISMATCH",
                        "Ce compte Keycloak est déjà rattaché à un autre profil donneur. "
                                + "Réinitialisez la base de démonstration MS1.");
            }
            donor.setKeycloakUserId(sub);
            donor = donorRepository.save(donor);
            log.info("Identifiant Keycloak enregistré pour le donneur {} (login {})", donor.getId(), username);
        } else if (!storedSub.equals(sub)) {
            throw new ConflictException("DONOR_IDENTITY_MISMATCH",
                    "Ce profil donneur est rattaché à un autre compte Keycloak (realm recréé ?). "
                            + "Réinitialisez la base de démonstration MS1.");
        }
        return donor;
    }

    /**
     * Contrôle de propriété : le personnel (COLLECTION_AGENT, ADMIN) accède à tout ;
     * un donneur n'accède qu'à son propre profil, sinon 403 DONOR_NOT_OWNED.
     */
    private void checkOwnership(Donor target) {
        boolean staff = currentUser.hasRole("COLLECTION_AGENT") || currentUser.hasRole("ADMIN");
        if (staff) {
            return;
        }
        Long currentId;
        try {
            currentId = resolveCurrentDonor().getId();
        } catch (ResourceNotFoundException ex) {
            // Donneur sans profil : l'identifiant demandé existe mais ne lui appartient pas
            currentId = null;
        }
        if (currentId == null || !currentId.equals(target.getId())) {
            throw new ForbiddenOperationException("DONOR_NOT_OWNED", "Ce donneur n'est pas le vôtre");
        }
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