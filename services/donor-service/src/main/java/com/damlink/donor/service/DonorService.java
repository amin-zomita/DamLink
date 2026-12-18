package com.damlink.donor.service;

import com.damlink.donor.config.BusinessDates;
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
import com.damlink.donor.messaging.EventPublisher;
import com.damlink.donor.messaging.event.DonorSnapshotPayload;
import com.damlink.donor.messaging.event.EventEnvelope;
import com.damlink.donor.messaging.event.EventTypes;
import com.damlink.donor.repository.DeferralRepository;
import com.damlink.donor.repository.DonorRepository;
import com.damlink.donor.security.CurrentUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
public class DonorService {

    private static final Logger log = LoggerFactory.getLogger(DonorService.class);

    /** Longueur de la colonne deferrals.reason. */
    private static final int REASON_MAX_LENGTH = 255;

    private final DonorRepository donorRepository;
    private final DeferralRepository deferralRepository;
    private final CurrentUser currentUser;
    private final int minDaysBetweenDonations;
    private final int rejectionDeferralDays;
    private final EventPublisher eventPublisher;
    private final EntityManager entityManager;

    public DonorService(DonorRepository donorRepository,
                        DeferralRepository deferralRepository,
                        CurrentUser currentUser,
                        DonorProperties properties,
                        EventPublisher eventPublisher,
                        EntityManager entityManager) {
        this.donorRepository = donorRepository;
        this.deferralRepository = deferralRepository;
        this.currentUser = currentUser;
        this.minDaysBetweenDonations = properties.minDaysBetweenDonations();
        this.rejectionDeferralDays = properties.rejectionDeferralDays();
        this.eventPublisher = eventPublisher;
        this.entityManager = entityManager;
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
        Donor saved = donorRepository.save(donor);

        // donor.registered porte déjà l'éligibilité : pas de donor.eligibility.changed en plus
        EligibilityResponse eligibility = evaluate(saved);
        rememberPublished(saved, eligibility);
        publish(EventTypes.DONOR_REGISTERED, saved, eligibility);
        return DonorMapper.toResponse(saved);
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
        Donor donor = findDonorForUpdate(donorId);

        LocalDate start = request.startDate() != null ? request.startDate() : BusinessDates.today();
        LocalDate end = request.permanent() ? null : request.endDate();
        if (!request.permanent() && end == null) {
            throw new BadRequestException("DEFERRAL_END_DATE_REQUIRED",
                    "endDate est obligatoire pour un ajournement non permanent");
        }
        if (end != null && end.isBefore(start)) {
            throw new BadRequestException("DEFERRAL_END_DATE_INVALID",
                    "endDate doit être postérieure à startDate");
        }

        Deferral saved = saveDeferral(donor, request.reason(), start, end, request.permanent());
        syncEligibility(donor);
        return DonorMapper.toResponse(saved);
    }

    /**
     * Don prélevé par MS2 (donation.collected, contrat §4.2). Un don plus ancien que le dernier connu
     * ne fait reculer aucune date. Donneur inconnu : WARN, sans erreur.
     */
    @Transactional
    public void recordDonation(Long donorId, BloodGroup bloodGroup, Instant collectedAt) {
        Optional<Donor> found = donorRepository.findByIdForUpdate(donorId);
        if (found.isEmpty()) {
            log.warn("Don ignore : donneur {} inconnu", donorId);
            return;
        }
        Donor donor = found.get();
        if (bloodGroup != null && bloodGroup != donor.getBloodGroup()) {
            log.warn("Donneur {} : groupe du don {} different du profil {}, profil conserve",
                    donorId, bloodGroup, donor.getBloodGroup());
        }
        LocalDate donationDate = BusinessDates.dateOf(collectedAt);
        if (donor.getLastDonationDate() != null && donationDate.isBefore(donor.getLastDonationDate())) {
            log.info("Donneur {} : don du {} plus ancien que le dernier connu ({}), dates conservees",
                    donorId, donationDate, donor.getLastDonationDate());
        } else {
            donor.setLastDonationDate(donationDate);
            donor.setNextEligibleDate(latest(donor.getNextEligibleDate(),
                    donationDate.plusDays(minDaysBetweenDonations)));
        }
        syncEligibility(donor);
    }

    /**
     * Poche rejetée par MS3 pour motif médical (bag.rejected, contrat §4.2) : ajournement de précaution non permanent.
     * La date de fin est incluse : le donneur redevient éligible à début + rejectionDeferralDays.
     * Donneur inconnu : WARN, sans erreur.
     */
    @Transactional
    public void deferAfterRejectedBag(Long donorId, String bagCode, String reason, Instant rejectedAt) {
        Optional<Donor> found = donorRepository.findByIdForUpdate(donorId);
        if (found.isEmpty()) {
            log.warn("Rejet de la poche {} ignore : donneur {} inconnu", bagCode, donorId);
            return;
        }
        Donor donor = found.get();
        LocalDate start = BusinessDates.dateOf(rejectedAt);
        String text = "Poche " + bagCode + " rejetée : " + reason;
        saveDeferral(donor, text.length() > REASON_MAX_LENGTH ? text.substring(0, REASON_MAX_LENGTH) : text,
                start, start.plusDays(rejectionDeferralDays - 1L), false);
        syncEligibility(donor);
    }

    /** Identifiants de tous les donneurs, pour le contrôle périodique. */
    @Transactional(readOnly = true)
    public List<Long> findAllDonorIds() {
        return donorRepository.findAllIds();
    }

    /** Contrôle périodique d'un donneur : publie la fin d'un délai ou d'un ajournement. */
    @Transactional
    public void refreshEligibility(Long donorId) {
        donorRepository.findByIdForUpdate(donorId).ifPresent(this::syncEligibility);
    }

    @Transactional
    public DonorResponse update(Long id, CreateDonorRequest request) {
        Donor donor = findDonorForUpdate(id);
        checkOwnership(donor);
        return applyUpdate(donor, request);
    }

    /** Modification du profil du donneur connecté (PUT /donors/me). */
    @Transactional
    public DonorResponse updateMe(CreateDonorRequest request) {
        Donor donor = resolveCurrentDonor();
        lockAndReload(donor);
        return applyUpdate(donor, request);
    }

    // Le donneur est déjà verrouillé par l'appelant
    private DonorResponse applyUpdate(Donor donor, CreateDonorRequest request) {
        if (!request.cin().equals(donor.getCin()) && donorRepository.existsByCin(request.cin())) {
            throw new ConflictException("CIN_ALREADY_EXISTS", "CIN déjà utilisé");
        }
        if (!request.email().equals(donor.getEmail()) && donorRepository.existsByEmail(request.email())) {
            throw new ConflictException("EMAIL_ALREADY_EXISTS", "E-mail déjà utilisé");
        }

        // Seuls les champs transmis à MS7 déclenchent donor.updated (contrat §4.1)
        boolean snapshotChanged = donor.getBloodGroup() != request.bloodGroup()
                || !Objects.equals(donor.getLatitude(), request.latitude())
                || !Objects.equals(donor.getLongitude(), request.longitude());

        donor.setFullName(request.fullName());
        donor.setEmail(request.email());
        donor.setCin(request.cin());
        donor.setBloodGroup(request.bloodGroup());
        donor.setCity(request.city());
        donor.setLatitude(request.latitude());
        donor.setLongitude(request.longitude());

        Donor saved = donorRepository.save(donor);
        if (snapshotChanged) {
            publish(EventTypes.DONOR_UPDATED, saved, evaluate(saved));
        }
        return DonorMapper.toResponse(saved);
    }

    /**
     * Désactivation (contrat §2.3) : rien n'est supprimé, le donneur passe à INACTIVE et l'événement est
     * toujours publié, même s'il était déjà non éligible. Sans effet sur un donneur déjà désactivé.
     */
    @Transactional
    public void deactivate(Long id) {
        Donor donor = findDonorForUpdate(id);
        checkOwnership(donor);
        if (donor.getStatus() == DonorStatus.INACTIVE) {
            return;
        }
        donor.setStatus(DonorStatus.INACTIVE);
        EligibilityResponse eligibility = evaluate(donor);
        rememberPublished(donor, eligibility);
        publish(EventTypes.DONOR_ELIGIBILITY_CHANGED, donor, eligibility);
        log.info("Donneur {} desactive", id);
    }

    /**
     * Donneur correspondant au jeton courant (contrat §2.1) : recherche par login Keycloak,
     * puis par "sub" ; enregistre le "sub" au premier appel ; 409 si un autre "sub" est déjà rattaché.
     * Retrouvé par "sub" avec un login différent (modifié dans Keycloak) : login mis à jour et publié.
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
        if (username != null && !username.equals(donor.getKeycloakUsername())) {
            updateUsername(donor, username);
        }
        return donor;
    }

    /** Login modifié dans Keycloak (contrat §2.1) : verrou, car l'événement porte l'état complet du donneur. */
    private void updateUsername(Donor donor, String username) {
        lockAndReload(donor);
        if (username.equals(donor.getKeycloakUsername())) {
            return; // déjà fait par un appel concurrent
        }
        donor.setKeycloakUsername(username);
        donorRepository.save(donor);
        publish(EventTypes.DONOR_UPDATED, donor, evaluate(donor));
        log.info("Login Keycloak du donneur {} mis a jour : {}", donor.getId(), username);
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

    private Donor findDonorForUpdate(Long id) {
        return donorRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("DONOR_NOT_FOUND", "Donneur introuvable : " + id));
    }

    /**
     * Verrouille un donneur déjà chargé et relit son état : une requête avec verrou ne rafraîchit pas
     * une entité déjà présente dans la session. Les modifications en attente sont d'abord écrites.
     */
    private void lockAndReload(Donor donor) {
        entityManager.flush();
        entityManager.refresh(donor, LockModeType.PESSIMISTIC_WRITE);
    }

    private Deferral saveDeferral(Donor donor, String reason, LocalDate start, LocalDate end, boolean permanent) {
        Deferral deferral = new Deferral();
        deferral.setDonor(donor);
        deferral.setReason(reason);
        deferral.setStartDate(start);
        deferral.setEndDate(end);
        deferral.setPermanent(permanent);
        return deferralRepository.save(deferral);
    }

    /**
     * Seule évaluation de l'éligibilité (contrat §2.2). nextEligibleDate = premier jour où le donneur peut
     * redonner : le plus tardif entre la fin du délai entre dons et la fin de l'ajournement en cours + 1 jour.
     */
    private EligibilityResponse evaluate(Donor donor) {
        if (donor.getStatus() == DonorStatus.INACTIVE) {
            return new EligibilityResponse(donor.getId(), false, "INACTIVE", null);
        }
        LocalDate today = BusinessDates.today();
        if (deferralRepository.existsByDonorIdAndPermanentTrue(donor.getId())) {
            return new EligibilityResponse(donor.getId(), false, "PERMANENT_DEFERRAL", null);
        }
        LocalDate next = donor.getNextEligibleDate();
        Optional<LocalDate> deferralEnd = deferralRepository.findLatestActiveEndDate(donor.getId(), today);
        if (deferralEnd.isPresent()) {
            return new EligibilityResponse(donor.getId(), false, "ACTIVE_DEFERRAL",
                    latest(next, deferralEnd.get().plusDays(1)));
        }
        if (next != null && today.isBefore(next)) {
            return new EligibilityResponse(donor.getId(), false, "MIN_DELAY_NOT_ELAPSED", next);
        }
        return new EligibilityResponse(donor.getId(), true, "OK", next);
    }

    /**
     * Appelée après tout changement possible d'éligibilité, sur un donneur verrouillé : met à jour le
     * statut et publie donor.eligibility.changed si l'état diffère du dernier état communiqué.
     */
    private void syncEligibility(Donor donor) {
        EligibilityResponse eligibility = evaluate(donor);
        refreshStatus(donor, eligibility);

        boolean alreadyPublished = Objects.equals(donor.getPublishedEligible(), eligibility.eligible())
                && Objects.equals(donor.getPublishedNextEligibleDate(), eligibility.nextEligibleDate());
        if (!alreadyPublished) {
            rememberPublished(donor, eligibility);
            publish(EventTypes.DONOR_ELIGIBILITY_CHANGED, donor, eligibility);
        }
    }

    private static void refreshStatus(Donor donor, EligibilityResponse result) {
        if (donor.getStatus() == DonorStatus.INACTIVE) {
            return; // une désactivation n'est jamais annulée par un don ou un ajournement
        }
        if (result.eligible()) {
            donor.setStatus(DonorStatus.ELIGIBLE);
        } else if (result.reason().contains("DEFERRAL")) {
            donor.setStatus(DonorStatus.DEFERRED);
        } else {
            donor.setStatus(DonorStatus.NOT_ELIGIBLE);
        }
    }

    private static void rememberPublished(Donor donor, EligibilityResponse eligibility) {
        donor.setPublishedEligible(eligibility.eligible());
        donor.setPublishedNextEligibleDate(eligibility.nextEligibleDate());
    }

    /** Publie l'état complet du donneur ; l'envoi à RabbitMQ a lieu après le commit (RabbitEventRelay). */
    private void publish(String type, Donor donor, EligibilityResponse eligibility) {
        Instant occurredAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        eventPublisher.publish(EventEnvelope.of(type, EventTypes.SOURCE, occurredAt,
                new DonorSnapshotPayload(donor.getId(), donor.getKeycloakUsername(), donor.getBloodGroup(),
                        donor.getLatitude(), donor.getLongitude(), eligibility.eligible(),
                        eligibility.nextEligibleDate(), occurredAt)));
    }

    private static LocalDate latest(LocalDate a, LocalDate b) {
        return a == null || b.isAfter(a) ? b : a;
    }
}
