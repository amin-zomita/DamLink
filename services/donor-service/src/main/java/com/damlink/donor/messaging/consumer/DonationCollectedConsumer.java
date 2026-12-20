package com.damlink.donor.messaging.consumer;

import com.damlink.donor.config.RabbitMQConfig;
import com.damlink.donor.domain.ProcessedEvent;
import com.damlink.donor.messaging.event.DonationCollectedPayload;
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
 * Consommateur de donation.collected (contrat §4.2) : enregistre la date du don et le délai avant
 * le prochain. Idempotent par eventId (processed_events, même transaction). Aucun appel à un autre
 * service (règle d'or 5). Champ exigé absent ou 3 échecs : DLQ.
 */
@Component
public class DonationCollectedConsumer {

    private static final Logger log = LoggerFactory.getLogger(DonationCollectedConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final DonorService donorService;

    public DonationCollectedConsumer(ProcessedEventRepository processedEvents, DonorService donorService) {
        this.processedEvents = processedEvents;
        this.donorService = donorService;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_DONATION_COLLECTED)
    @Transactional
    public void onDonationCollected(EventEnvelope<DonationCollectedPayload> event) {
        if (event == null || event.eventId() == null) {
            throw new AmqpRejectAndDontRequeueException("donation.collected refuse : enveloppe sans eventId");
        }
        if (processedEvents.existsById(event.eventId())) {
            log.info("Evenement {} {} deja traite : ignore", EventTypes.DONATION_COLLECTED, event.eventId());
            return;
        }
        DonationCollectedPayload payload = event.payload();
        validate(event, payload);
        donorService.recordDonation(payload.donorId(), payload.bloodGroup(), payload.collectedAt());
        processedEvents.save(new ProcessedEvent(event.eventId(), EventTypes.DONATION_COLLECTED, Instant.now()));
        log.info("Evenement {} {} traite (donneur {}, poche {})", EventTypes.DONATION_COLLECTED, event.eventId(),
                payload.donorId(), payload.bagCode());
    }

    private static void validate(EventEnvelope<?> event, DonationCollectedPayload payload) {
        if (payload == null) {
            throw new AmqpRejectAndDontRequeueException(
                    "donation.collected " + event.eventId() + " refuse : payload absent");
        }
        List<String> missing = new ArrayList<>();
        if (payload.donorId() == null) {
            missing.add("donorId");
        }
        if (payload.bagCode() == null || payload.bagCode().isBlank()) {
            missing.add("bagCode");
        }
        if (payload.collectedAt() == null) {
            missing.add("collectedAt");
        }
        if (!missing.isEmpty()) {
            throw new AmqpRejectAndDontRequeueException("donation.collected " + event.eventId()
                    + " refuse : champs obligatoires absents " + missing);
        }
    }
}
