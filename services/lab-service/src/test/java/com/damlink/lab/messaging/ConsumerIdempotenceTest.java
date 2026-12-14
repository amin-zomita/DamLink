package com.damlink.lab.messaging;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import com.damlink.lab.domain.BloodGroup;
import com.damlink.lab.domain.ProcessedEvent;
import com.damlink.lab.messaging.consumer.DonationCollectedConsumer;
import com.damlink.lab.messaging.consumer.TransfusionReactionConsumer;
import com.damlink.lab.messaging.event.DonationCollectedPayload;
import com.damlink.lab.messaging.event.EventEnvelope;
import com.damlink.lab.messaging.event.EventTypes;
import com.damlink.lab.messaging.event.TransfusionReactionPayload;
import com.damlink.lab.repository.ProcessedEventRepository;
import com.damlink.lab.service.AnalysisService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConsumerIdempotenceTest {

    @Mock ProcessedEventRepository processedEvents;
    @Mock AnalysisService analysisService;

    @Test
    void donationCollected_firstDelivery_isProcessedAndRemembered() {
        var consumer = new DonationCollectedConsumer(processedEvents, analysisService);
        var event = EventEnvelope.of(EventTypes.DONATION_COLLECTED,
                new DonationCollectedPayload(1L, "DL-1", 2L, BloodGroup.O_NEG, Instant.now()));
        when(processedEvents.existsById(event.eventId())).thenReturn(false);

        consumer.onDonationCollected(event);

        verify(analysisService).createFromEvent(event.payload());
        verify(processedEvents).save(any(ProcessedEvent.class));
    }

    @Test
    void donationCollected_sameEventIdTwice_hasASingleEffect() {
        var consumer = new DonationCollectedConsumer(processedEvents, analysisService);
        var event = EventEnvelope.of(EventTypes.DONATION_COLLECTED,
                new DonationCollectedPayload(1L, "DL-1", 2L, BloodGroup.O_NEG, Instant.now()));
        when(processedEvents.existsById(event.eventId())).thenReturn(false, true);

        consumer.onDonationCollected(event);
        consumer.onDonationCollected(event);

        verify(analysisService, times(1)).createFromEvent(event.payload());
        verify(processedEvents, times(1)).save(any(ProcessedEvent.class));
    }

    @Test
    void donationCollected_withoutCollectedAt_goesToDlqWithoutEffect() {
        var consumer = new DonationCollectedConsumer(processedEvents, analysisService);
        var event = EventEnvelope.of(EventTypes.DONATION_COLLECTED,
                new DonationCollectedPayload(1L, "DL-1", 2L, BloodGroup.O_NEG, null));

        assertThatThrownBy(() -> consumer.onDonationCollected(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);

        verify(analysisService, never()).createFromEvent(any());
        verify(processedEvents, never()).save(any());
    }

    @Test
    void reactionReported_sameEventIdTwice_hasASingleEffect() {
        var consumer = new TransfusionReactionConsumer(processedEvents, analysisService);
        var event = EventEnvelope.of(EventTypes.TRANSFUSION_REACTION_REPORTED,
                new TransfusionReactionPayload(5L, "DL-1", "FEVER", "SEVERE", Instant.now()));
        when(processedEvents.existsById(event.eventId())).thenReturn(false, true);

        consumer.onReactionReported(event);
        consumer.onReactionReported(event);

        verify(analysisService, times(1)).requestReview(event.payload());
    }

    @Test
    void alreadyProcessed_neverTouchesTheService() {
        var consumer = new TransfusionReactionConsumer(processedEvents, analysisService);
        var event = EventEnvelope.of(EventTypes.TRANSFUSION_REACTION_REPORTED,
                new TransfusionReactionPayload(5L, "DL-1", null, null, null));
        when(processedEvents.existsById(event.eventId())).thenReturn(true);

        consumer.onReactionReported(event);

        verify(analysisService, never()).requestReview(any());
        verify(processedEvents, never()).save(any());
    }
}
