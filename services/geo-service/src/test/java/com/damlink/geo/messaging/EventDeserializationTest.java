package com.damlink.geo.messaging;

import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.messaging.consumer.DonorUpdatedConsumer;
import com.damlink.geo.messaging.consumer.StockLevelCriticalConsumer;
import com.damlink.geo.messaging.event.DonorSnapshotPayload;
import com.damlink.geo.messaging.event.EventEnvelope;
import com.damlink.geo.messaging.event.StockLevelCriticalPayload;
import com.damlink.geo.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Autowired;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le convertisseur JSON reconstruit EventEnvelope<payload> à partir de la signature du listener,
 * sans en-tête __TypeId__ (message publié par un autre service ou depuis la console RabbitMQ),
 * en ignorant les champs inconnus (productType).
 */
@ServiceIntegrationTest
class EventDeserializationTest {

    @Autowired
    private Jackson2JsonMessageConverter converter;

    @Test
    void stockLevelCritical_fromMs4Json_unknownFieldIgnored() throws Exception {
        String json = """
                {"eventId":"3d6f1c52-7b8e-4f0a-a2c4-91e5d7b0c3aa","type":"stock.level.critical","version":1,
                 "occurredAt":"2026-12-09T09:20:00Z","source":"stock-service",
                 "payload":{"centerId":1,"centerName":"CNTS Tunis","latitude":36.8065,"longitude":10.1815,
                 "bloodGroup":"O_NEG","availableUnits":9,"threshold":10,"detectedAt":"2026-12-09T09:20:00Z",
                 "productType":"RED_CELLS"}}""";
        Type type = StockLevelCriticalConsumer.class.getMethod("onStockLevelCritical", EventEnvelope.class)
                .getGenericParameterTypes()[0];

        EventEnvelope<?> envelope = (EventEnvelope<?>) converter.fromMessage(message(json, type));

        assertThat(envelope.payload()).isInstanceOf(StockLevelCriticalPayload.class);
        StockLevelCriticalPayload p = (StockLevelCriticalPayload) envelope.payload();
        assertThat(p.bloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(p.availableUnits()).isEqualTo(9);
    }

    @Test
    void donorSnapshot_fromContractJson() throws Exception {
        String json = """
                {"eventId":"8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11","type":"donor.updated","version":1,
                 "occurredAt":"2026-12-09T11:30:00Z","source":"donor-service",
                 "payload":{"donorId":1,"keycloakUsername":"donor1","bloodGroup":"O_NEG","latitude":36.8335,
                 "longitude":10.1815,"eligible":false,"nextEligibleDate":"2027-02-03","occurredAt":"2026-12-09T11:30:00Z"}}""";
        Type type = DonorUpdatedConsumer.class.getMethod("onDonorUpdated", EventEnvelope.class)
                .getGenericParameterTypes()[0];

        EventEnvelope<?> envelope = (EventEnvelope<?>) converter.fromMessage(message(json, type));

        DonorSnapshotPayload p = (DonorSnapshotPayload) envelope.payload();
        assertThat(p.eligible()).isFalse();
        assertThat(p.nextEligibleDate()).isEqualTo(LocalDate.of(2027, 2, 3));
    }

    private static Message message(String json, Type type) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setInferredArgumentType(type);
        return new Message(json.getBytes(StandardCharsets.UTF_8), properties);
    }
}
