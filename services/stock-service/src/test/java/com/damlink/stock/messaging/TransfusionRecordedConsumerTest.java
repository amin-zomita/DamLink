package com.damlink.stock.messaging;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.StockMovement;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.messaging.consumer.TransfusionRecordedConsumer;
import com.damlink.stock.messaging.event.EventEnvelope;
import com.damlink.stock.messaging.event.TransfusionRecordedPayload;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.ProcessedEventRepository;
import com.damlink.stock.repository.StockMovementRepository;
import com.damlink.stock.support.DbFixture;
import com.damlink.stock.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Consommateur de transfusion.recorded appelé directement (guide §13.1) : effet, idempotence, refus. */
@ServiceIntegrationTest
class TransfusionRecordedConsumerTest {

    private static final String CODE = "DL-2026-900003";

    @Autowired
    private TransfusionRecordedConsumer consumer;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private BloodUnitRepository unitRepository;
    @Autowired
    private StockMovementRepository movementRepository;
    @Autowired
    private ProcessedEventRepository processedEventRepository;

    private DbFixture db;
    private StorageCenter center;

    @BeforeEach
    void setUp() {
        db = new DbFixture(context);
        db.clear();
        center = db.center("CNTS-TUNIS", true);
        db.deliveredWithCode(center, CODE, 1);
    }

    @Test
    void normal_deliveredBecomesTransfused_withTransfusionMovement() {
        EventEnvelope<TransfusionRecordedPayload> event = event(UUID.randomUUID(), CODE, 1L);

        consumer.onTransfusionRecorded(event);

        assertThat(unitRepository.findByCode(CODE).orElseThrow().getStatus()).isEqualTo(UnitStatus.TRANSFUSED);
        List<StockMovement> movements = movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc(CODE);
        assertThat(movements).singleElement().satisfies(m -> {
            assertThat(m.getType()).isEqualTo(MovementType.TRANSFUSION);
            assertThat(m.getFromStatus()).isEqualTo(UnitStatus.DELIVERED);
            assertThat(m.getToStatus()).isEqualTo(UnitStatus.TRANSFUSED);
            assertThat(m.getActor()).isEqualTo("event:transfusion.recorded");
            assertThat(m.getReason()).isEqualTo("Transfusion 15");
        });
        assertThat(processedEventRepository.findById(event.eventId())).hasValueSatisfying(
                p -> assertThat(p.getType()).isEqualTo("transfusion.recorded"));
    }

    @Test
    void sameEventIdTwice_oneEffect_oneProcessedEvent() {
        EventEnvelope<TransfusionRecordedPayload> event = event(UUID.randomUUID(), CODE, 1L);

        consumer.onTransfusionRecorded(event);
        consumer.onTransfusionRecorded(event);

        assertThat(movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc(CODE)).hasSize(1);
        assertThat(processedEventRepository.count()).isEqualTo(1);
    }

    @Test
    void alreadyTransfused_newEventId_noEffect_eventIdRecorded() {
        consumer.onTransfusionRecorded(event(UUID.randomUUID(), CODE, 1L));
        UUID second = UUID.randomUUID();

        consumer.onTransfusionRecorded(event(second, CODE, 1L));

        assertThat(movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc(CODE)).hasSize(1);
        assertThat(processedEventRepository.existsById(second)).isTrue();
    }

    @Test
    void unknownUnit_rejected() {
        EventEnvelope<TransfusionRecordedPayload> event = event(UUID.randomUUID(), "DL-2026-999999", 1L);

        assertThatThrownBy(() -> consumer.onTransfusionRecorded(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining("DL-2026-999999").hasMessageContaining("introuvable");
        assertThat(processedEventRepository.existsById(event.eventId())).isFalse();
    }

    @Test
    void otherHospital_rejected_unitUnchanged() {
        EventEnvelope<TransfusionRecordedPayload> event = event(UUID.randomUUID(), CODE, 2L);

        assertThatThrownBy(() -> consumer.onTransfusionRecorded(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining("pas à l'hôpital 2");
        assertThat(unitRepository.findByCode(CODE).orElseThrow().getStatus()).isEqualTo(UnitStatus.DELIVERED);
        assertThat(movementRepository.findByUnitCodeOrderByOccurredAtAscIdAsc(CODE)).isEmpty();
        assertThat(processedEventRepository.existsById(event.eventId())).isFalse();
    }

    @Test
    void otherStatus_rejected() {
        BloodUnit available = db.available(center, BloodGroup.O_NEG, 10);
        EventEnvelope<TransfusionRecordedPayload> event = event(UUID.randomUUID(), available.getCode(), 1L);

        assertThatThrownBy(() -> consumer.onTransfusionRecorded(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining("AVAILABLE");
        assertThat(unitRepository.findByCode(available.getCode()).orElseThrow().getStatus()).isEqualTo(UnitStatus.AVAILABLE);
    }

    @Test
    void incompletePayload_rejected() {
        EventEnvelope<TransfusionRecordedPayload> event = new EventEnvelope<>(UUID.randomUUID(), "transfusion.recorded", 1,
                Instant.now(), "transfusion-service", new TransfusionRecordedPayload(15L, CODE, null, Instant.now()));

        assertThatThrownBy(() -> consumer.onTransfusionRecorded(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining("hospitalId");
    }

    private static EventEnvelope<TransfusionRecordedPayload> event(UUID eventId, String unitCode, Long hospitalId) {
        return new EventEnvelope<>(eventId, "transfusion.recorded", 1, Instant.now(), "transfusion-service",
                new TransfusionRecordedPayload(15L, unitCode, hospitalId, Instant.parse("2026-12-09T16:40:00Z")));
    }
}
