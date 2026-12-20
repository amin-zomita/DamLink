package com.damlink.geo.service;

import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.DonorLocation;
import com.damlink.geo.exception.BusinessRuleException;
import com.damlink.geo.messaging.event.DonorSnapshotPayload;
import com.damlink.geo.repository.DonorLocationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static com.damlink.geo.support.TestData.NOW;
import static com.damlink.geo.support.TestData.snapshot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DonorLocationServiceTest {

    private static final Instant T1 = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-09T11:30:00Z");

    @Mock
    private DonorLocationRepository repository;

    private DonorLocationService service;

    @BeforeEach
    void setUp() {
        service = new DonorLocationService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void unknownDonor_isCreated() {
        when(repository.findById(1L)).thenReturn(Optional.empty());

        service.applySnapshot("donor.registered", snapshot(1L, BloodGroup.O_NEG, 36.8335, 10.1815, true, T1), true);

        DonorLocation saved = captureSaved();
        assertThat(saved.getDonorId()).isEqualTo(1L);
        assertThat(saved.getKeycloakUsername()).isEqualTo("donor1");
        assertThat(saved.getBloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(saved.getLatitude()).isEqualTo(36.8335);
        assertThat(saved.getLongitude()).isEqualTo(10.1815);
        assertThat(saved.isEligible()).isTrue();
        assertThat(saved.getLastEventAt()).isEqualTo(T1);
        assertThat(saved.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void knownDonor_isUpdated_withNewerEvent() {
        when(repository.findById(2L)).thenReturn(Optional.of(existing(2L, BloodGroup.A_POS, T1)));

        service.applySnapshot("donor.updated", snapshot(2L, BloodGroup.A_POS, 36.8065, 10.2488, false, T2), true);

        DonorLocation saved = captureSaved();
        assertThat(saved.isEligible()).isFalse();
        assertThat(saved.getLastEventAt()).isEqualTo(T2);
    }

    @Test
    void olderEvent_isIgnored() {
        when(repository.findById(2L)).thenReturn(Optional.of(existing(2L, BloodGroup.A_POS, T2)));

        service.applySnapshot("donor.updated", snapshot(2L, BloodGroup.A_POS, 36.8065, 10.2488, false, T1), true);

        verify(repository, never()).save(any());
    }

    @Test
    void withoutCoordinates_latitudeAndLongitudeAreNull() {
        when(repository.findById(1L)).thenReturn(Optional.of(existing(1L, BloodGroup.O_NEG, T1)));

        // longitude seule absente : la position entière est effacée
        service.applySnapshot("donor.updated", snapshot(1L, BloodGroup.O_NEG, 36.8335, null, true, T2), true);

        DonorLocation saved = captureSaved();
        assertThat(saved.getLatitude()).isNull();
        assertThat(saved.getLongitude()).isNull();
    }

    @Test
    void eligibilityChanged_withoutBloodGroup_keepsKnownGroup() {
        when(repository.findById(1L)).thenReturn(Optional.of(existing(1L, BloodGroup.O_NEG, T1)));

        service.applySnapshot("donor.eligibility.changed", snapshot(1L, null, 36.8335, 10.1815, false, T2), false);

        DonorLocation saved = captureSaved();
        assertThat(saved.getBloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(saved.isEligible()).isFalse();
    }

    @Test
    void eligibilityChanged_unknownDonorWithoutBloodGroup_isIgnored() {
        when(repository.findById(7L)).thenReturn(Optional.empty());

        service.applySnapshot("donor.eligibility.changed", snapshot(7L, null, null, null, true, T1), false);

        verify(repository, never()).save(any());
    }

    @Test
    void registered_withoutBloodGroup_throwsInvalidEventPayload() {
        assertThatThrownBy(() -> service.applySnapshot("donor.registered",
                snapshot(1L, null, 36.8, 10.1, true, T1), true))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_EVENT_PAYLOAD");
    }

    @Test
    void missingOccurredAt_throwsInvalidEventPayload() {
        DonorSnapshotPayload p = new DonorSnapshotPayload(1L, "donor1", BloodGroup.O_NEG, null, null, true, null, null);

        assertThatThrownBy(() -> service.applySnapshot("donor.updated", p, true))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_EVENT_PAYLOAD");
    }

    private DonorLocation captureSaved() {
        ArgumentCaptor<DonorLocation> captor = ArgumentCaptor.forClass(DonorLocation.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    private static DonorLocation existing(Long id, BloodGroup group, Instant lastEventAt) {
        DonorLocation d = new DonorLocation(id);
        d.setBloodGroup(group);
        d.setEligible(true);
        d.setLatitude(36.8);
        d.setLongitude(10.2);
        d.setLastEventAt(lastEventAt);
        d.setUpdatedAt(lastEventAt);
        return d;
    }
}
