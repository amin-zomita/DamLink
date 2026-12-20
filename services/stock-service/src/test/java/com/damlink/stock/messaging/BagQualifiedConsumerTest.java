package com.damlink.stock.messaging;

import com.damlink.stock.config.StockProperties;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StockMovement;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.messaging.consumer.BagQualifiedConsumer;
import com.damlink.stock.messaging.event.BagQualifiedPayload;
import com.damlink.stock.messaging.event.EventEnvelope;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.ProcessedEventRepository;
import com.damlink.stock.repository.StockLevelAlertStateRepository;
import com.damlink.stock.repository.StockMovementRepository;
import com.damlink.stock.service.StockLevelMonitor;
import com.damlink.stock.support.DbFixture;
import com.damlink.stock.support.ServiceIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Consommateur de bag.qualified appelé directement (guide §13.1) : effet, idempotence, refus. */
@ServiceIntegrationTest
class BagQualifiedConsumerTest {

    @Autowired
    private BagQualifiedConsumer consumer;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private BloodUnitRepository unitRepository;
    @Autowired
    private StockMovementRepository movementRepository;
    @Autowired
    private ProcessedEventRepository processedEventRepository;
    @Autowired
    private StockLevelAlertStateRepository alertStateRepository;
    @Autowired
    private StockLevelMonitor stockLevelMonitor;
    @Autowired
    private StockProperties properties;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private Jackson2JsonMessageConverter messageConverter;

    private DbFixture db;
    private StorageCenter center;
    private Long previousDefaultCenterId;

    @BeforeEach
    void setUp() {
        db = new DbFixture(context);
        db.clear();
        center = db.center("CNTS-TUNIS", true);
        previousDefaultCenterId = properties.getDefaultCenterId();
        properties.setDefaultCenterId(center.getId());   // les identifiants H2 ne repartent pas de 1
    }

    @AfterEach
    void restore() {
        properties.setDefaultCenterId(previousDefaultCenterId);
    }

    @Test
    void normal_createsAvailableUnit_entryMovementByEvent_andRecordsEventId() {
        EventEnvelope<BagQualifiedPayload> event = event(UUID.randomUUID(), payload("DL-2026-000042", center.getId(),
                ProductType.PLASMA, LocalDate.of(2027, 1, 19)));

        consumer.onBagQualified(event);

        BloodUnit unit = unitRepository.findByCode("DL-2026-000042").orElseThrow();
        assertThat(unit.getStatus()).isEqualTo(UnitStatus.AVAILABLE);
        assertThat(unit.getBloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(unit.getProductType()).isEqualTo(ProductType.PLASMA);
        assertThat(unit.getExpiryDate()).isEqualTo(LocalDate.of(2027, 1, 19));
        assertThat(unit.getDonationId()).isEqualTo(42L);
        assertThat(unit.getCenter().getId()).isEqualTo(center.getId());
        List<StockMovement> movements = movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc("DL-2026-000042");
        assertThat(movements).singleElement().satisfies(m -> {
            assertThat(m.getType()).isEqualTo(MovementType.ENTRY);
            assertThat(m.getFromStatus()).isNull();
            assertThat(m.getToStatus()).isEqualTo(UnitStatus.AVAILABLE);
            assertThat(m.getActor()).isEqualTo("event:bag.qualified");
        });
        assertThat(processedEventRepository.findById(event.eventId())).hasValueSatisfying(
                p -> assertThat(p.getType()).isEqualTo("bag.qualified"));
    }

    @Test
    void optionalFieldsAbsent_defaultsRedCells_shelfLife42Days_defaultCenter() {
        BagQualifiedPayload payload = new BagQualifiedPayload("DL-2026-000050", 50L, BloodGroup.A_POS, null,
                Instant.parse("2026-12-08T09:10:00Z"), Instant.parse("2026-12-09T11:00:00Z"), null, null);

        consumer.onBagQualified(event(UUID.randomUUID(), payload));

        BloodUnit unit = unitRepository.findByCode("DL-2026-000050").orElseThrow();
        assertThat(unit.getProductType()).isEqualTo(ProductType.RED_CELLS);
        assertThat(unit.getExpiryDate()).isEqualTo(LocalDate.of(2026, 12, 8).plusDays(42));
        assertThat(unit.getCenter().getId()).isEqualTo(center.getId());
    }

    @Test
    void sameEventIdTwice_oneUnit_oneMovement_oneProcessedEvent() {
        EventEnvelope<BagQualifiedPayload> event = event(UUID.randomUUID(), payload("DL-2026-000043", center.getId(), null, null));

        consumer.onBagQualified(event);
        consumer.onBagQualified(event);

        assertThat(unitRepository.findAll()).filteredOn(u -> u.getCode().equals("DL-2026-000043")).hasSize(1);
        assertThat(movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc("DL-2026-000043")).hasSize(1);
        assertThat(processedEventRepository.count()).isEqualTo(1);
    }

    @Test
    void knownBagCode_newEventId_ignoredButEventIdRecorded() {
        consumer.onBagQualified(event(UUID.randomUUID(), payload("DL-2026-000044", center.getId(), null, null)));
        UUID second = UUID.randomUUID();

        consumer.onBagQualified(event(second, payload("DL-2026-000044", center.getId(), null, null)));

        assertThat(movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc("DL-2026-000044")).hasSize(1);
        assertThat(processedEventRepository.existsById(second)).isTrue();
    }

    @Test
    void unknownCenter_rejectedToDlq_nothingRecorded() {
        EventEnvelope<BagQualifiedPayload> event = event(UUID.randomUUID(), payload("DL-2026-000045", 999_999L, null, null));

        assertThatThrownBy(() -> consumer.onBagQualified(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining("999999");
        assertThat(unitRepository.findByCode("DL-2026-000045")).isEmpty();
        assertThat(processedEventRepository.existsById(event.eventId())).isFalse();
    }

    @Test
    void inactiveCenter_rejectedToDlq() {
        StorageCenter inactive = db.center("CRTS-SFAX", false);
        EventEnvelope<BagQualifiedPayload> event = event(UUID.randomUUID(), payload("DL-2026-000046", inactive.getId(), null, null));

        assertThatThrownBy(() -> consumer.onBagQualified(event)).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(processedEventRepository.existsById(event.eventId())).isFalse();
    }

    @Test
    void missingMandatoryFields_rejectedWithExplicitMessage() {
        BagQualifiedPayload incomplete = new BagQualifiedPayload("DL-2026-000047", null, null, null,
                null, Instant.now(), null, center.getId());

        assertThatThrownBy(() -> consumer.onBagQualified(event(UUID.randomUUID(), incomplete)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining("donationId").hasMessageContaining("bloodGroup").hasMessageContaining("collectedAt");
        assertThatThrownBy(() -> consumer.onBagQualified(new EventEnvelope<>(null, "bag.qualified", 1, Instant.now(), "lab-service",
                payload("DL-2026-000048", center.getId(), null, null))))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }

    @Test
    void entryReachingThreshold_rearmsAlertState_withoutPublishing() {
        for (int i = 0; i < 9; i++) {
            db.available(center, BloodGroup.O_NEG, 20);
        }
        stockLevelMonitor.initialize();   // 9 < 10 : sous le seuil, sans publication
        assertThat(alertStateRepository.findByCenterIdAndBloodGroup(center.getId(), BloodGroup.O_NEG))
                .hasValueSatisfying(s -> assertThat(s.isBelowThreshold()).isTrue());

        consumer.onBagQualified(event(UUID.randomUUID(), payload("DL-2026-000049", center.getId(), null, LocalDate.now().plusDays(30))));

        assertThat(alertStateRepository.findByCenterIdAndBloodGroup(center.getId(), BloodGroup.O_NEG))
                .hasValueSatisfying(s -> assertThat(s.isBelowThreshold()).isFalse());
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    /** Le JSON publié par un autre service (sans __TypeId__) devient EventEnvelope<BagQualifiedPayload>. */
    @Test
    void jsonConverter_resolvesGenericEnvelope_andMalformedJsonFails() throws Exception {
        String json = """
                {"eventId":"11111111-1111-4111-8111-000000000042","type":"bag.qualified","version":1,
                 "occurredAt":"2026-12-09T11:00:00Z","source":"lab-service",
                 "payload":{"bagCode":"DL-2026-000042","donationId":42,"bloodGroup":"O_NEG","productType":"RED_CELLS",
                            "collectedAt":"2026-12-08T09:10:00Z","qualifiedAt":"2026-12-09T11:00:00Z",
                            "expiryDate":"2027-01-19","storageCenterId":1,"champInconnu":"ignore"}}""";

        Object converted = messageConverter.fromMessage(message(json));

        assertThat(converted).isInstanceOf(EventEnvelope.class);
        EventEnvelope<?> envelope = (EventEnvelope<?>) converted;
        assertThat(envelope.payload()).isEqualTo(new BagQualifiedPayload("DL-2026-000042", 42L, BloodGroup.O_NEG,
                ProductType.RED_CELLS, Instant.parse("2026-12-08T09:10:00Z"), Instant.parse("2026-12-09T11:00:00Z"),
                LocalDate.of(2027, 1, 19), 1L));
        assertThatThrownBy(() -> messageConverter.fromMessage(message("{\"eventId\": \"x\", ")))
                .isInstanceOf(MessageConversionException.class);
    }

    private Message message(String json) throws NoSuchMethodException {
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        Type parameterType = BagQualifiedConsumer.class.getMethod("onBagQualified", EventEnvelope.class)
                .getGenericParameterTypes()[0];
        props.setInferredArgumentType(parameterType);
        return new Message(json.getBytes(StandardCharsets.UTF_8), props);
    }

    private static BagQualifiedPayload payload(String bagCode, Long centerId, ProductType type, LocalDate expiry) {
        return new BagQualifiedPayload(bagCode, 42L, BloodGroup.O_NEG, type, Instant.parse("2026-12-08T09:10:00Z"),
                Instant.parse("2026-12-09T11:00:00Z"), expiry, centerId);
    }

    private static EventEnvelope<BagQualifiedPayload> event(UUID eventId, BagQualifiedPayload payload) {
        return new EventEnvelope<>(eventId, "bag.qualified", 1, Instant.now(), "lab-service", payload);
    }
}
