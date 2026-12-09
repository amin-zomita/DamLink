package com.damlink.lab.messaging;

import com.damlink.lab.config.RabbitMQConfig;
import com.damlink.lab.domain.BloodGroup;
import com.damlink.lab.messaging.event.DonationCollectedPayload;
import com.damlink.lab.messaging.event.EventEnvelope;
import com.damlink.lab.messaging.event.EventTypes;
import com.damlink.lab.messaging.event.TransfusionReactionPayload;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Vérifie le JSON réellement échangé et la règle « publier seulement après commit ». */
@SpringBootTest
class EventMessagingTest {

    @Autowired Jackson2JsonMessageConverter converter;
    @Autowired EventPublisher publisher;
    @Autowired TransactionTemplate tx;
    @MockitoBean RabbitTemplate rabbitTemplate;
    @MockitoBean JwtDecoder jwtDecoder;

    private Message json(String body) {
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(body.getBytes(StandardCharsets.UTF_8), props);
    }

    @Test
    void donationCollected_jsonFromAnotherService_isReadIntoTheEnvelope() {
        // JSON tel que MS2 l'envoie, avec des champs que MS3 ne connaît pas (siteId, campaignId, champ futur)
        Message message = json("""
                {"eventId":"8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11","type":"donation.collected","version":1,
                 "occurredAt":"2026-12-08T09:15:00Z","source":"collection-service",
                 "payload":{"donationId":42,"bagCode":"DL-2026-000042","donorId":7,"siteId":3,"campaignId":2,
                            "bloodGroup":"O_NEG","collectedAt":"2026-12-08T09:10:00Z","newField":"x"}}""");

        @SuppressWarnings("unchecked")
        EventEnvelope<DonationCollectedPayload> event = (EventEnvelope<DonationCollectedPayload>) converter.fromMessage(
                message, new ParameterizedTypeReference<EventEnvelope<DonationCollectedPayload>>() { });

        assertThat(event.eventId().toString()).isEqualTo("8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11");
        assertThat(event.occurredAt()).isEqualTo(Instant.parse("2026-12-08T09:15:00Z"));
        assertThat(event.payload().bagCode()).isEqualTo("DL-2026-000042");
        assertThat(event.payload().bloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(event.payload().collectedAt()).isEqualTo(Instant.parse("2026-12-08T09:10:00Z"));
    }

    @Test
    void reaction_jsonWithOnlyUnitCode_isAccepted() {
        Message message = json("""
                {"eventId":"11111111-1111-1111-1111-111111111111","type":"transfusion.reaction.reported","version":1,
                 "occurredAt":"2026-12-09T14:30:00Z","source":"transfusion-service","payload":{"unitCode":"DL-2026-000042"}}""");

        @SuppressWarnings("unchecked")
        EventEnvelope<TransfusionReactionPayload> event = (EventEnvelope<TransfusionReactionPayload>) converter.fromMessage(
                message, new ParameterizedTypeReference<EventEnvelope<TransfusionReactionPayload>>() { });

        assertThat(event.payload().unitCode()).isEqualTo("DL-2026-000042");
        assertThat(event.payload().severity()).isNull();
    }

    @Test
    void event_isSentToRabbitOnlyAfterCommit() {
        EventEnvelope<?> event = EventEnvelope.of(EventTypes.BAG_REJECTED, "payload");

        tx.executeWithoutResult(status -> {
            publisher.publish(event);
            verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
        });

        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE), eq("bag.rejected"), eq((Object) event));
    }

    @Test
    void event_isNeverSentWhenTheTransactionRollsBack() {
        EventEnvelope<?> event = EventEnvelope.of(EventTypes.BAG_QUALIFIED, "payload");

        tx.executeWithoutResult(status -> {
            publisher.publish(event);
            status.setRollbackOnly();
        });

        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
    }
}
