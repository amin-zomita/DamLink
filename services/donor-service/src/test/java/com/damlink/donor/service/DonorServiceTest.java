package com.damlink.donor.service;

import com.damlink.donor.config.DonorProperties;
import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Deferral;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.domain.DonorStatus;
import com.damlink.donor.dto.CreateDeferralRequest;
import com.damlink.donor.dto.CreateDonorRequest;
import com.damlink.donor.dto.EligibilityResponse;
import com.damlink.donor.exception.BadRequestException;
import com.damlink.donor.exception.ConflictException;
import com.damlink.donor.exception.ForbiddenOperationException;
import com.damlink.donor.exception.ResourceNotFoundException;
import com.damlink.donor.messaging.EventPublisher;
import com.damlink.donor.repository.DeferralRepository;
import com.damlink.donor.repository.DonorRepository;
import com.damlink.donor.security.CurrentUser;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DonorServiceTest {

    @Mock
    private DonorRepository donorRepository;

    @Mock
    private DeferralRepository deferralRepository;

    @Mock
    private CurrentUser currentUser;

    @Mock
    private EventPublisher eventPublisher;

    @Mock
    private EntityManager entityManager;

    private DonorService donorService;

    // "sub" Keycloak réalistes (UUID)
    private static final String SUB = "3f1c2b9e-7a4d-4e8b-9c1a-2b3c4d5e6f70";
    private static final String OTHER_SUB = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d";

    @BeforeEach
    void setUp() {
        donorService = new DonorService(donorRepository, deferralRepository, currentUser,
                new DonorProperties(56, 180), eventPublisher, entityManager);
        lenient().when(currentUser.hasRole("COLLECTION_AGENT")).thenReturn(true);
    }

    private CreateDonorRequest request() {
        return new CreateDonorRequest("Amine Ben Salah", "amine@example.tn", "12345678",
                BloodGroup.O_NEG, "Tunis", 36.8065, 10.1815);
    }

    private Donor donor() {
        Donor donor = new Donor();
        donor.setId(1L);
        donor.setFullName("Amine Ben Salah");
        donor.setEmail("amine@example.tn");
        donor.setCin("12345678");
        donor.setBloodGroup(BloodGroup.O_NEG);
        donor.setCity("Tunis");
        return donor;
    }

    // Règle 1 : CIN unique (409)
    @Test
    void create_withExistingCin_throwsConflict() {
        when(donorRepository.existsByCin("12345678")).thenReturn(true);

        assertThrows(ConflictException.class, () -> donorService.create(SUB, "donor1", request()));
        verify(donorRepository, never()).save(any());
    }

    // Règle 2 : e-mail unique (409)
    @Test
    void create_withExistingEmail_throwsConflict() {
        when(donorRepository.existsByEmail("amine@example.tn")).thenReturn(true);

        assertThrows(ConflictException.class, () -> donorService.create(SUB, "donor1", request()));
        verify(donorRepository, never()).save(any());
    }

    // Inscription valide : statut ELIGIBLE
    @Test
    void create_withValidRequest_savesEligibleDonor() {
        when(donorRepository.save(any(Donor.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = donorService.create(SUB, "donor1", request());

        assertEquals(DonorStatus.ELIGIBLE, response.status());
        assertEquals("12345678", response.cin());
    }

    // Règle 3 : un donneur ajourné (permanent) n'est pas éligible
    @Test
    void eligibility_withPermanentDeferral_isNotEligible() {
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor()));
        when(deferralRepository.existsByDonorIdAndPermanentTrue(1L)).thenReturn(true);

        EligibilityResponse result = donorService.eligibility(1L);

        assertFalse(result.eligible());
        assertEquals("PERMANENT_DEFERRAL", result.reason());
    }

    // Règle 3 : un donneur ajourné (période en cours) n'est pas éligible
    @Test
    void eligibility_withActiveDeferral_isNotEligible() {
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor()));
        LocalDate end = LocalDate.now().plusDays(5);
        when(deferralRepository.findLatestActiveEndDate(eq(1L), any(LocalDate.class)))
                .thenReturn(Optional.of(end));

        EligibilityResponse result = donorService.eligibility(1L);

        assertFalse(result.eligible());
        assertEquals("ACTIVE_DEFERRAL", result.reason());
        assertEquals(end.plusDays(1), result.nextEligibleDate());
    }

    // Règle 4 : délai minimal entre deux dons
    @Test
    void eligibility_whenMinDelayNotElapsed_isNotEligible() {
        Donor donor = donor();
        donor.setNextEligibleDate(LocalDate.now().plusDays(10));
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor));

        EligibilityResponse result = donorService.eligibility(1L);

        assertFalse(result.eligible());
        assertEquals("MIN_DELAY_NOT_ELAPSED", result.reason());
        assertEquals(donor.getNextEligibleDate(), result.nextEligibleDate());
    }

    // Cas nominal : aucun ajournement, aucun délai en cours
    @Test
    void eligibility_withoutDeferralNorDelay_isEligible() {
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor()));

        EligibilityResponse result = donorService.eligibility(1L);

        assertTrue(result.eligible());
        assertEquals("OK", result.reason());
    }

    // Donneur inconnu : 404
    @Test
    void eligibility_withUnknownDonor_throwsNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> donorService.eligibility(999L));
    }

    // Ajournement non permanent sans date de fin : 400
    @Test
    void addDeferral_nonPermanentWithoutEndDate_throwsBadRequest() {
        when(donorRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(donor()));
        CreateDeferralRequest request = new CreateDeferralRequest("Fièvre", null, null, false);

        assertThrows(BadRequestException.class, () -> donorService.addDeferral(1L, request));
        verify(deferralRepository, never()).save(any());
    }

    // Ajournement permanent : le statut du donneur passe à DEFERRED
    @Test
    void addDeferral_permanent_setsDonorStatusDeferred() {
        Donor donor = donor();
        when(donorRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(donor));
        when(deferralRepository.save(any(Deferral.class))).thenAnswer(inv -> inv.getArgument(0));
        when(deferralRepository.existsByDonorIdAndPermanentTrue(1L)).thenReturn(true);
        CreateDeferralRequest request = new CreateDeferralRequest("Maladie chronique", null, null, true);

        var response = donorService.addDeferral(1L, request);

        assertTrue(response.permanent());
        assertEquals(DonorStatus.DEFERRED, donor.getStatus());
    }

    // Propriété des données : un donneur ne voit pas l'éligibilité d'un autre (403)
    @Test
    void eligibility_ofAnotherDonor_throwsForbidden() {
        Donor donor = donor();
        donor.setKeycloakUserId(OTHER_SUB);
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor));
        when(currentUser.hasRole("COLLECTION_AGENT")).thenReturn(false);
        when(currentUser.id()).thenReturn(SUB);

        assertThrows(ForbiddenOperationException.class, () -> donorService.eligibility(1L));
    }

    // Update valide : met à jour les champs et retourne la réponse
    @Test
    void update_withValidRequest_updatesAndReturnsResponse() {
        when(donorRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(donor()));
        when(donorRepository.save(any(Donor.class))).thenAnswer(inv -> inv.getArgument(0));
        CreateDonorRequest updatedRequest = new CreateDonorRequest("Amine Modifié", "amine@example.tn",
                "12345678", BloodGroup.A_POS, "Sfax", 34.7406, 10.7603);

        var response = donorService.update(1L, updatedRequest);

        assertEquals("Amine Modifié", response.fullName());
        assertEquals("Sfax", response.city());
        assertEquals(BloodGroup.A_POS, response.bloodGroup());
        verify(donorRepository).save(any(Donor.class));
    }

    // Update : CIN déjà utilisé par un autre donneur (409)
    @Test
    void update_withDuplicateCin_throwsConflict() {
        when(donorRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(donor()));
        when(donorRepository.existsByCin("99999999")).thenReturn(true);
        CreateDonorRequest updatedRequest = new CreateDonorRequest("Amine Ben Salah", "amine@example.tn",
                "99999999", BloodGroup.O_NEG, "Tunis", 36.8065, 10.1815);

        assertThrows(ConflictException.class, () -> donorService.update(1L, updatedRequest));
        verify(donorRepository, never()).save(any());
    }

    // Update : donneur inconnu (404)
    @Test
    void update_withUnknownDonor_throwsNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> donorService.update(999L, request()));
    }

    // Update : donneur non possédé par l'utilisateur courant (403)
    @Test
    void update_ofAnotherDonor_throwsForbidden() {
        Donor donor = donor();
        donor.setKeycloakUserId(OTHER_SUB);
        when(donorRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(donor));
        when(currentUser.hasRole("COLLECTION_AGENT")).thenReturn(false);
        when(currentUser.id()).thenReturn(SUB);

        assertThrows(ForbiddenOperationException.class, () -> donorService.update(1L, request()));
        verify(donorRepository, never()).save(any());
    }

    // Désactivation : le donneur est conservé au statut INACTIVE
    @Test
    void deactivate_withExistingDonor_keepsDonorInactive() {
        Donor donor = donor();
        when(donorRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(donor));

        donorService.deactivate(1L);

        assertEquals(DonorStatus.INACTIVE, donor.getStatus());
        verify(donorRepository, never()).delete(any());
    }

    // Désactivation : donneur inconnu (404)
    @Test
    void deactivate_withUnknownDonor_throwsNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> donorService.deactivate(999L));
        verify(donorRepository, never()).delete(any());
    }

    // Désactivation : donneur non possédé par l'utilisateur courant (403)
    @Test
    void deactivate_ofAnotherDonor_throwsForbidden() {
        Donor donor = donor();
        donor.setKeycloakUserId(OTHER_SUB);
        when(donorRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(donor));
        when(currentUser.hasRole("COLLECTION_AGENT")).thenReturn(false);
        when(currentUser.id()).thenReturn(SUB);

        assertThrows(ForbiddenOperationException.class, () -> donorService.deactivate(1L));
        verify(donorRepository, never()).delete(any());
    }

    // --- Lot B1 : identité du donneur courant (contrat §2.1) ---

    private void actAsDonor(String sub, String username) {
        // lenient : /me et /me/eligibility ne consultent pas les rôles
        lenient().when(currentUser.hasRole("COLLECTION_AGENT")).thenReturn(false);
        when(currentUser.id()).thenReturn(sub);
        when(currentUser.username()).thenReturn(username);
    }

    // Donneur de démo rattaché par login : le "sub" est enregistré au premier appel
    @Test
    void getMe_firstCall_linksByUsernameAndStoresSub() {
        Donor donor = donor();
        donor.setKeycloakUsername("donor1");
        actAsDonor(SUB, "donor1");
        when(donorRepository.findByKeycloakUsername("donor1")).thenReturn(Optional.of(donor));
        when(donorRepository.save(any(Donor.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = donorService.getMe();

        assertEquals(1L, response.id());
        assertEquals(SUB, donor.getKeycloakUserId());
        verify(donorRepository, times(1)).save(donor);
    }

    // Deuxième appel avec le même "sub" : aucune réécriture
    @Test
    void getMe_secondCallWithSameSub_doesNotRewrite() {
        Donor donor = donor();
        donor.setKeycloakUsername("donor1");
        donor.setKeycloakUserId(SUB);
        actAsDonor(SUB, "donor1");
        when(donorRepository.findByKeycloakUsername("donor1")).thenReturn(Optional.of(donor));

        var response = donorService.getMe();

        assertEquals(1L, response.id());
        verify(donorRepository, never()).save(any());
    }

    // "sub" différent de celui déjà enregistré : 409 DONOR_IDENTITY_MISMATCH
    @Test
    void getMe_withDifferentSub_throwsIdentityMismatch() {
        Donor donor = donor();
        donor.setKeycloakUsername("donor1");
        donor.setKeycloakUserId(OTHER_SUB);
        actAsDonor(SUB, "donor1");
        when(donorRepository.findByKeycloakUsername("donor1")).thenReturn(Optional.of(donor));

        ConflictException ex = assertThrows(ConflictException.class, () -> donorService.getMe());

        assertEquals("DONOR_IDENTITY_MISMATCH", ex.getCode());
        verify(donorRepository, never()).save(any());
    }

    // Sans login dans le jeton : recherche par "sub"
    @Test
    void getMe_withoutUsername_fallsBackToSub() {
        Donor donor = donor();
        donor.setKeycloakUserId(SUB);
        actAsDonor(SUB, null);
        when(donorRepository.findByKeycloakUserId(SUB)).thenReturn(Optional.of(donor));

        assertEquals(1L, donorService.getMe().id());
        verify(donorRepository, never()).findByKeycloakUsername(any());
    }

    // Aucun donneur pour ce compte : 404 DONOR_NOT_FOUND
    @Test
    void getMe_withoutProfile_throwsNotFound() {
        actAsDonor(SUB, "donor9");

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> donorService.getMe());

        assertEquals("DONOR_NOT_FOUND", ex.getCode());
    }

    // Éligibilité du donneur connecté
    @Test
    void myEligibility_returnsEvaluationOfCurrentDonor() {
        Donor donor = donor();
        donor.setKeycloakUsername("donor1");
        donor.setKeycloakUserId(SUB);
        actAsDonor(SUB, "donor1");
        when(donorRepository.findByKeycloakUsername("donor1")).thenReturn(Optional.of(donor));

        EligibilityResponse result = donorService.myEligibility();

        assertEquals(1L, result.donorId());
        assertTrue(result.eligible());
        assertEquals("OK", result.reason());
        assertNull(result.nextEligibleDate());
    }

    // Propriété : un DONOR rattaché par login voit sa propre éligibilité (200)
    @Test
    void eligibility_ofOwnProfileLinkedByUsername_isAllowed() {
        Donor donor = donor();
        donor.setKeycloakUsername("donor1");
        actAsDonor(SUB, "donor1");
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor));
        when(donorRepository.findByKeycloakUsername("donor1")).thenReturn(Optional.of(donor));
        when(donorRepository.save(any(Donor.class))).thenAnswer(inv -> inv.getArgument(0));

        EligibilityResponse result = donorService.eligibility(1L);

        assertEquals(1L, result.donorId());
        assertEquals(SUB, donor.getKeycloakUserId());
    }

    // Propriété : un DONOR rattaché ne voit pas l'éligibilité d'un autre donneur (403)
    @Test
    void eligibility_ofOtherDonorWhenLinkedByUsername_throwsForbidden() {
        Donor mine = donor();
        mine.setKeycloakUsername("donor1");
        mine.setKeycloakUserId(SUB);
        Donor other = donor();
        other.setId(2L);
        other.setKeycloakUsername("donor2");
        actAsDonor(SUB, "donor1");
        when(donorRepository.findById(2L)).thenReturn(Optional.of(other));
        when(donorRepository.findByKeycloakUsername("donor1")).thenReturn(Optional.of(mine));

        ForbiddenOperationException ex = assertThrows(ForbiddenOperationException.class,
                () -> donorService.eligibility(2L));

        assertEquals("DONOR_NOT_OWNED", ex.getCode());
    }

    // Propriété : identifiant inexistant => 404 avant tout contrôle de propriété
    @Test
    void eligibility_ofUnknownIdAsDonor_throwsNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> donorService.eligibility(999L));
        verify(currentUser, never()).id();
    }

    // Inscription : login Keycloak déjà rattaché => 409 DONOR_ALREADY_REGISTERED
    @Test
    void create_withAlreadyLinkedUsername_throwsConflict() {
        when(donorRepository.existsByKeycloakUsername("donor1")).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> donorService.create(SUB, "donor1", request()));

        assertEquals("DONOR_ALREADY_REGISTERED", ex.getCode());
        verify(donorRepository, never()).save(any());
    }

    // Inscription : "sub" déjà rattaché => 409 DONOR_ALREADY_REGISTERED
    @Test
    void create_withAlreadyLinkedSub_throwsConflict() {
        when(donorRepository.findByKeycloakUserId(SUB)).thenReturn(Optional.of(donor()));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> donorService.create(SUB, "donor1", request()));

        assertEquals("DONOR_ALREADY_REGISTERED", ex.getCode());
        verify(donorRepository, never()).save(any());
    }

    // Inscription : le "sub" et le login du jeton sont enregistrés
    @Test
    void create_storesSubAndUsername() {
        when(donorRepository.save(any(Donor.class))).thenAnswer(inv -> inv.getArgument(0));

        donorService.create(SUB, "donor1", request());

        verify(donorRepository).save(org.mockito.ArgumentMatchers.argThat(d ->
                SUB.equals(d.getKeycloakUserId()) && "donor1".equals(d.getKeycloakUsername())));
    }
}