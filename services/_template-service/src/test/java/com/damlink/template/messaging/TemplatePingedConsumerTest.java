package com.damlink.template.messaging;

import com.damlink.template.exception.BusinessRuleException;
import com.damlink.template.messaging.consumer.TemplatePingedConsumer;
import com.damlink.template.messaging.event.EventEnvelope;
import com.damlink.template.messaging.event.PingPayload;
import com.damlink.template.repository.ProcessedEventRepository;
import com.damlink.template.repository.SampleRepository;
import com.damlink.template.support.ServiceIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Autowired;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Consommateur appelé directement (guide §13.1) : traitement, idempotence, refus. */
@ServiceIntegrationTest
class TemplatePingedConsumerTest {

    @Autowired
    private TemplatePingedConsumer consumer;
    @Autowired
    private SampleRepository sampleRepository;
    @Autowired
    private ProcessedEventRepository processedEventRepository;
    @Autowired
    private Jackson2JsonMessageConverter messageConverter;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void sameEventIdTwice_createsOnlyOneSample() {
        EventEnvelope<PingPayload> event = ping(UUID.randomUUID(), "idempotence");

        consumer.onTemplatePinged(event);
        consumer.onTemplatePinged(event);

        assertThat(sampleRepository.findAll()).filteredOn(s -> s.getName().equals("ping: idempotence")).hasSize(1);
        assertThat(processedEventRepository.existsById(event.eventId())).isTrue();
    }

    @Test
    void blankMessage_throwsBusinessRuleException_andEventNotRecorded() {
        EventEnvelope<PingPayload> event = ping(UUID.randomUUID(), "  ");

        assertThatThrownBy(() -> consumer.onTemplatePinged(event))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_PING");
        assertThat(processedEventRepository.existsById(event.eventId())).isFalse();
    }

    /**
     * Le convertisseur JSON reconstruit EventEnvelope<PingPayload> à partir du type générique
     * du paramètre du listener, même sans en-tête __TypeId__ (message publié par un autre
     * service ou depuis la console RabbitMQ).
     */
    @Test
    void jsonConverter_resolvesGenericEnvelopeFromListenerSignature() throws Exception {
        UUID eventId = UUID.randomUUID();
        byte[] body = objectMapper.writeValueAsString(ping(eventId, "bonjour")).getBytes(StandardCharsets.UTF_8);
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        Type parameterType = TemplatePingedConsumer.class
                .getMethod("onTemplatePinged", EventEnvelope.class).getGenericParameterTypes()[0];
        properties.setInferredArgumentType(parameterType);

        Object converted = messageConverter.fromMessage(new Message(body, properties));

        assertThat(converted).isInstanceOf(EventEnvelope.class);
        EventEnvelope<?> envelope = (EventEnvelope<?>) converted;
        assertThat(envelope.eventId()).isEqualTo(eventId);
        assertThat(envelope.payload()).isEqualTo(new PingPayload("bonjour"));
    }

    private static EventEnvelope<PingPayload> ping(UUID eventId, String message) {
        return new EventEnvelope<>(eventId, "template.pinged", 1, Instant.now(), "test", new PingPayload(message));
    }
}
