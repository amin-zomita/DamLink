package com.damlink.collection.messaging;

import com.damlink.collection.entity.Donation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class CollectionEventPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final ApplicationEventPublisher applicationEventPublisher;

    public void publishDonationCollected(Donation donation) {
        DonationCollectedPayload payload = new DonationCollectedPayload(
                donation.getId(), donation.getBagCode(), donation.getDonorId(),
                donation.getBloodGroup(), donation.getCollectedAt());
        applicationEventPublisher.publishEvent(new DonationCollectedEvent(
                UUID.randomUUID(), RabbitMQConfig.ROUTING_DONATION_COLLECTED, 1,
                donation.getCollectedAt() == null ? Instant.now() : donation.getCollectedAt(),
                "collection-service", payload));
    }

    /** Après commit. RabbitMQ arrêté : échec journalisé, le don reste enregistré (pas d'Outbox, guide §12.4). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void relayAfterCommit(DonationCollectedEvent event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, event.type(), event);
            log.info("Événement RabbitMQ publié: {} (donationId={})", event.type(), event.payload().donationId());
        } catch (AmqpException ex) {
            log.error("Échec de publication {} {} : {}", event.type(), event.eventId(), ex.getMessage());
        }
    }
}
