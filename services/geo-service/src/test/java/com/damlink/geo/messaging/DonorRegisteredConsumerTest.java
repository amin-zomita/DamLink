package com.damlink.geo.messaging;

import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.DonorLocation;
import com.damlink.geo.domain.ProcessedEvent;
import com.damlink.geo.exception.BusinessRuleException;
import com.damlink.geo.messaging.consumer.DonorRegisteredConsumer;
import com.damlink.geo.messaging.event.DonorSnapshotPayload;
import com.damlink.geo.messaging.event.EventEnvelope;
import com.damlink.geo.repository.DonorLocationRepository;
import com.damlink.geo.repository.ProcessedEventRepository;
import com.damlink.geo.service.DonorLocationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static com.damlink.geo.support.TestData.NOW;
import static com.damlink.geo.support.TestData.snapshot;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Consommateur donor.registered appelé directement (guide §13.1) : idempotence et payload invalide. */
@ExtendWith(MockitoExtension.class)
class DonorRegisteredConsumerTest {

    @Mock
    private ProcessedEventRepository processedEvents;
    @Mock
    private DonorLocationRepository donorLocations;

    private DonorLocationService service;
    private DonorRegisteredConsumer consumer;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = spy(new DonorLocationService(donorLocations, clock));
        consumer = new DonorRegisteredConsumer(processedEvents, service, clock);
    }

    @Test
    void sameEventIdTwice_appliesOnlyOnce() {
        EventEnvelope<DonorSnapshotPayload> event = envelope(snapshot(1L, BloodGroup.O_NEG, 36.8335, 10.1815, true, NOW));
        when(processedEvents.existsById(event.eventId())).thenReturn(false, true);
        when(donorLocations.findById(1L)).thenReturn(Optional.empty());

        consumer.onDonorRegistered(event);
        consumer.onDonorRegistered(event);

        verify(service, times(1)).applySnapshot("donor.registered", event.payload(), true);
        verify(donorLocations, times(1)).save(any(DonorLocation.class));
        verify(processedEvents, times(1)).save(any(ProcessedEvent.class));
    }

    @Test
    void missingBloodGroup_throwsInvalidEventPayload_andEventNotRecorded() {
        EventEnvelope<DonorSnapshotPayload> event = envelope(new DonorSnapshotPayload(1L, "donor1", null, 36.8335, 10.1815, true, null, NOW));
        when(processedEvents.existsById(event.eventId())).thenReturn(false);

        assertThatThrownBy(() -> consumer.onDonorRegistered(event))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_EVENT_PAYLOAD");
        verify(processedEvents, never()).save(any());
        verify(donorLocations, never()).save(any());
    }

    private static EventEnvelope<DonorSnapshotPayload> envelope(DonorSnapshotPayload payload) {
        return new EventEnvelope<>(UUID.randomUUID(), "donor.registered", 1, NOW, "donor-service", payload);
    }
}
