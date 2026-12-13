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
import com.damlink.donor.repository.DeferralRepository;
import com.damlink.donor.repository.DonorRepository;
import com.damlink.donor.security.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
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

    private DonorService donorService;

    @BeforeEach
    void setUp() {
        donorService = new DonorService(donorRepository, deferralRepository, currentUser, new DonorProperties(56));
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

        assertThrows(ConflictException.class, () -> donorService.create("donor1", request()));
        verify(donorRepository, never()).save(any());
    }

    // Règle 2 : e-mail unique (409)
    @Test
    void create_withExistingEmail_throwsConflict() {
        when(donorRepository.existsByEmail("amine@example.tn")).thenReturn(true);

        assertThrows(ConflictException.class, () -> donorService.create("donor1", request()));
        verify(donorRepository, never()).save(any());
    }

    // Inscription valide : statut ELIGIBLE
    @Test
    void create_withValidRequest_savesEligibleDonor() {
        when(donorRepository.save(any(Donor.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = donorService.create("donor1", request());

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
        when(deferralRepository
                .existsByDonorIdAndPermanentFalseAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        eq(1L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(true);

        EligibilityResponse result = donorService.eligibility(1L);

        assertFalse(result.eligible());
        assertEquals("ACTIVE_DEFERRAL", result.reason());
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
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor()));
        CreateDeferralRequest request = new CreateDeferralRequest("Fièvre", null, null, false);

        assertThrows(BadRequestException.class, () -> donorService.addDeferral(1L, request));
        verify(deferralRepository, never()).save(any());
    }

    // Ajournement permanent : le statut du donneur passe à DEFERRED
    @Test
    void addDeferral_permanent_setsDonorStatusDeferred() {
        Donor donor = donor();
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor));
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
        donor.setKeycloakUserId("kc-1");
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor));
        when(currentUser.hasRole("COLLECTION_AGENT")).thenReturn(false);
        when(currentUser.id()).thenReturn("kc-2");

        assertThrows(ForbiddenOperationException.class, () -> donorService.eligibility(1L));
    }

    // Update valide : met à jour les champs et retourne la réponse
    @Test
    void update_withValidRequest_updatesAndReturnsResponse() {
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor()));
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
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor()));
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
        donor.setKeycloakUserId("kc-1");
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor));
        when(currentUser.hasRole("COLLECTION_AGENT")).thenReturn(false);
        when(currentUser.id()).thenReturn("kc-2");

        assertThrows(ForbiddenOperationException.class, () -> donorService.update(1L, request()));
        verify(donorRepository, never()).save(any());
    }

    // Delete valide : supprime le donneur existant
    @Test
    void delete_withExistingDonor_deletesDonor() {
        Donor donor = donor();
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor));

        donorService.delete(1L);

        verify(donorRepository).delete(donor);
    }

    // Delete : donneur inconnu (404)
    @Test
    void delete_withUnknownDonor_throwsNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> donorService.delete(999L));
        verify(donorRepository, never()).delete(any());
    }

    // Delete : donneur non possédé par l'utilisateur courant (403)
    @Test
    void delete_ofAnotherDonor_throwsForbidden() {
        Donor donor = donor();
        donor.setKeycloakUserId("kc-1");
        when(donorRepository.findById(1L)).thenReturn(Optional.of(donor));
        when(currentUser.hasRole("COLLECTION_AGENT")).thenReturn(false);
        when(currentUser.id()).thenReturn("kc-2");

        assertThrows(ForbiddenOperationException.class, () -> donorService.delete(1L));
        verify(donorRepository, never()).delete(any());
    }
}