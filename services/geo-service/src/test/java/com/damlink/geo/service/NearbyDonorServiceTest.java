package com.damlink.geo.service;

import com.damlink.geo.config.GeoProperties;
import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.exception.InvalidRequestParameterException;
import com.damlink.geo.repository.DonorLocationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;

import static com.damlink.geo.support.TestData.NOW;
import static com.damlink.geo.support.TestData.view;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NearbyDonorServiceTest {

    @Mock
    private DonorLocationRepository repository;

    private NearbyDonorService service;

    @BeforeEach
    void setUp() {
        service = new NearbyDonorService(repository, new GeoProperties(10, 100, 50), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void withoutRadius_usesDefaultRadius_compatibleGroups_today_andRoundsDistance() {
        when(repository.findNearby(anyDouble(), anyDouble(), anyDouble(), any(), any(), anyInt()))
                .thenReturn(List.of(view(1L, "donor1", BloodGroup.O_NEG, 3.005640859, null)));

        var result = service.searchNearby(36.8065, 10.1815, null, BloodGroup.A_POS);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> groups = ArgumentCaptor.forClass(Collection.class);
        verify(repository).findNearby(eq(36.8065), eq(10.1815), eq(10_000.0), groups.capture(),
                eq(LocalDate.of(2026, 12, 10)), eq(50));
        assertThat(groups.getValue()).containsExactlyInAnyOrder("A_POS", "A_NEG", "O_POS", "O_NEG");
        assertThat(result).singleElement().satisfies(r -> assertThat(r.distanceKm()).isEqualTo(3.01));
    }

    @Test
    void radiusAboveMax_throwsValidationError() {
        assertThatThrownBy(() -> service.searchNearby(36.8, 10.1, 150.0, BloodGroup.O_NEG))
                .isInstanceOf(InvalidRequestParameterException.class)
                .extracting("field").isEqualTo("radiusKm");
        verifyNoInteractions(repository);
    }
}
