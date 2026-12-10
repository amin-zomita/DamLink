package com.damlink.geo.messaging;

import com.damlink.geo.config.GeoProperties;
import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.EmergencyAlert;
import com.damlink.geo.domain.ProcessedEvent;
import com.damlink.geo.exception.BusinessRuleException;
import com.damlink.geo.messaging.consumer.StockLevelCriticalConsumer;
import com.damlink.geo.messaging.event.EventEnvelope;
import com.damlink.geo.messaging.event.StockLevelCriticalPayload;
import com.damlink.geo.repository.AlertRecipientRepository;
import com.damlink.geo.repository.EmergencyAlertRepository;
import com.damlink.geo.repository.ProcessedEventRepository;
import com.damlink.geo.security.CurrentUser;
import com.damlink.geo.service.AlertService;
import com.damlink.geo.service.NearbyDonorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static com.damlink.geo.support.TestData.NOW;
import static com.damlink.geo.support.TestData.TUNIS_LAT;
import static com.damlink.geo.support.TestData.TUNIS_LON;
import static com.damlink.geo.support.TestData.critical;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Consommateur appelé directement (guide §13.1) : idempotence et payload invalide. */
@ExtendWith(MockitoExtension.class)
class StockLevelCriticalConsumerTest {

    @Mock
    private ProcessedEventRepository processedEvents;
    @Mock
    private EmergencyAlertRepository alerts;

    private AlertService alertService;
    private StockLevelCriticalConsumer consumer;

    @BeforeEach
    void setUp() {
        NearbyDonorService nearby = mock(NearbyDonorService.class);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        alertService = spy(new AlertService(alerts, mock(AlertRecipientRepository.class), nearby,
                new GeoProperties(10, 100, 50), clock, mock(CurrentUser.class)));
        consumer = new StockLevelCriticalConsumer(processedEvents, alertService, clock);
    }

    @Test
    void sameEventIdTwice_createsOnlyOneAlert() {
        EventEnvelope<StockLevelCriticalPayload> event = envelope(critical(BloodGroup.O_NEG));
        when(processedEvents.existsById(event.eventId())).thenReturn(false, true);
        when(alerts.save(any(EmergencyAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        consumer.onStockLevelCritical(event);
        consumer.onStockLevelCritical(event);

        verify(alertService, times(1)).onStockCritical(event.eventId(), event.payload());
        verify(alerts, times(1)).save(any(EmergencyAlert.class));
        verify(processedEvents, times(1)).save(any(ProcessedEvent.class));
    }

    @Test
    void missingBloodGroup_throwsInvalidEventPayload_andEventNotRecorded() {
        EventEnvelope<StockLevelCriticalPayload> event = envelope(
                new StockLevelCriticalPayload(1L, "CNTS Tunis", TUNIS_LAT, TUNIS_LON, null, 4, 10, NOW));
        when(processedEvents.existsById(event.eventId())).thenReturn(false);

        assertThatThrownBy(() -> consumer.onStockLevelCritical(event))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_EVENT_PAYLOAD");
        verify(processedEvents, never()).save(any());
    }

    private static EventEnvelope<StockLevelCriticalPayload> envelope(StockLevelCriticalPayload payload) {
        return new EventEnvelope<>(UUID.randomUUID(), "stock.level.critical", 1, NOW, "stock-service", payload);
    }
}
