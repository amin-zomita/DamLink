package com.damlink.donor.config;

import com.damlink.donor.domain.Deferral;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.domain.DonorStatus;
import com.damlink.donor.messaging.event.DonorSnapshotPayload;
import com.damlink.donor.service.DonorService;
import com.damlink.donor.service.EligibilityRefreshScheduler;
import com.damlink.donor.support.DonorTestSupport;
import com.damlink.donor.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Contrôle périodique (contrat §4.1) ; le composant est absent du profil test, il est donc créé ici. */
@ServiceIntegrationTest
class EligibilityRefreshTest extends DonorTestSupport {

    @Autowired
    private DonorService donorService;

    private EligibilityRefreshScheduler scheduler;

    @BeforeEach
    void createScheduler() {
        scheduler = new EligibilityRefreshScheduler(donorService);
    }

    private static Donor ineligibleUntil(LocalDate next, DonorStatus status) {
        Donor donor = newDonor("donor1");
        donor.setStatus(status);
        donor.setPublishedEligible(false);
        donor.setPublishedNextEligibleDate(next);
        return donor;
    }

    @Test
    void endOfMinDelay_publishesEligibleOnce() {
        LocalDate today = BusinessDates.today();
        Donor donor = ineligibleUntil(today, DonorStatus.NOT_ELIGIBLE);
        donor.setNextEligibleDate(today);
        donorRepository.save(donor);

        scheduler.refreshEligibilities();
        scheduler.refreshEligibilities();

        DonorSnapshotPayload payload = onlySnapshot("donor.eligibility.changed");
        assertThat(payload.eligible()).isTrue();
        assertThat(payload.nextEligibleDate()).isEqualTo(today);
        assertThat(reload(donor).getStatus()).isEqualTo(DonorStatus.ELIGIBLE);
    }

    // L'ajournement s'est terminé hier (fin incluse) : le donneur est éligible aujourd'hui
    @Test
    void endOfDeferral_publishesEligibleOnce() {
        LocalDate today = BusinessDates.today();
        Donor donor = donorRepository.save(ineligibleUntil(today, DonorStatus.DEFERRED));
        Deferral deferral = new Deferral();
        deferral.setDonor(donor);
        deferral.setReason("Voyage");
        deferral.setStartDate(today.minusDays(10));
        deferral.setEndDate(today.minusDays(1));
        deferralRepository.save(deferral);

        scheduler.refreshEligibilities();
        scheduler.refreshEligibilities();

        assertThat(onlySnapshot("donor.eligibility.changed").eligible()).isTrue();
        assertThat(reload(donor).getStatus()).isEqualTo(DonorStatus.ELIGIBLE);
    }

    @Test
    void demoData_publishesNothing() throws Exception {
        new DataInitializer().seedDonors(donorRepository, deferralRepository).run();

        scheduler.refreshEligibilities();

        nothingPublished();
        Donor donor1 = donorRepository.findByKeycloakUsername("donor1").orElseThrow();
        assertThat(donor1.getLatitude()).isEqualTo(36.8335);
        assertThat(donor1.getLongitude()).isEqualTo(10.1815);
        Donor donor2 = donorRepository.findByKeycloakUsername("donor2").orElseThrow();
        assertThat(donor2.getCity()).isEqualTo("Tunis");
        assertThat(donor2.getLatitude()).isEqualTo(36.8065);
        assertThat(donor2.getLongitude()).isEqualTo(10.2488);
        assertThat(donor2.getStatus()).isEqualTo(DonorStatus.DEFERRED);
    }

    @Test
    void failureOnOneDonor_doesNotStopTheOthers() {
        DonorService failing = mock(DonorService.class);
        when(failing.findAllDonorIds()).thenReturn(List.of(1L, 2L, 3L));
        doThrow(new IllegalStateException("echec simule")).when(failing).refreshEligibility(1L);

        new EligibilityRefreshScheduler(failing).refreshEligibilities();

        verify(failing).refreshEligibility(2L);
        verify(failing).refreshEligibility(3L);
    }
}
