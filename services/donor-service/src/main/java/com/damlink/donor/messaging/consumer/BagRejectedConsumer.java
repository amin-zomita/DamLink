package com.damlink.donor.messaging.consumer;

import com.damlink.donor.config.RabbitMQConfig;
import com.damlink.donor.domain.ProcessedEvent;
import com.damlink.donor.messaging.event.BagRejectedPayload;
import com.damlink.donor.messaging.event.EventEnvelope;
import com.damlink.donor.messaging.event.EventTypes;
import com.damlink.donor.repository.ProcessedEventRepository;
import com.damlink.donor.service.DonorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Consommateur de bag.rejected (contrat §4.2) : ajournement de précaution du donneur, pour tout
 * rejet. Idempotent par eventId (processed_events, même transaction). Aucun appel à un autre
 * service (règle d'or 5). Champ exigé absent ou 3 échecs : DLQ.
 */
@Component
public class BagRejectedConsumer {

    private static final Logger log = LoggerFactory.getLogger(BagRejectedConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final DonorService donorService;

    public BagRejectedConsumer(ProcessedEventRepository processedEvents, DonorService donorService) {
        this.processedEvents = processedEvents;
        this.donorService = donorService;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_BAG_REJECTED)
    @Transactional
    public void onBagRejected(EventEnvelope<BagRejectedPayload> event) {
        if (event == null || event.eventId() == null) {
            throw new AmqpRejectAndDontRequeueException("bag.rejected refuse : enveloppe sans eventId");
        }
        if (processedEvents.existsById(event.eventId())) {
            log.info("Evenement {} {} deja traite : ignore", EventTypes.BAG_REJECTED, event.eventId());
            return;
        }
        BagRejectedPayload payload = event.payload();
        validate(event, payload);
        donorService.deferAfterRejectedBag(payload.donorId(), payload.bagCode(), payload.reason(),
                payload.rejectedAt());
        processedEvents.save(new ProcessedEvent(event.eventId(), EventTypes.BAG_REJECTED, Instant.now()));
        log.info("Evenement {} {} traite (donneur {}, poche {})", EventTypes.BAG_REJECTED, event.eventId(),
                payload.donorId(), payload.bagCode());
    }

    private static void validate(EventEnvelope<?> event, BagRejectedPayload payload) {
        if (payload == null) {
            throw new AmqpRejectAndDontRequeueException("bag.rejected " + event.eventId() + " refuse : payload absent");
        }
        List<String> missing = new ArrayList<>();
        if (payload.donorId() == null) {
            missing.add("donorId");
        }
        if (payload.bagCode() == null || payload.bagCode().isBlank()) {
            missing.add("bagCode");
        }
        if (payload.reason() == null || payload.reason().isBlank()) {
            missing.add("reason");
        }
        if (payload.rejectedAt() == null) {
            missing.add("rejectedAt");
        }
        if (!missing.isEmpty()) {
            throw new AmqpRejectAndDontRequeueException("bag.rejected " + event.eventId()
                    + " refuse : champs obligatoires absents " + missing);
        }
    }
}
