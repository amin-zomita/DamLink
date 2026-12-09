package com.damlink.collection.messaging;

import com.damlink.collection.entity.Donation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class CollectionEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    public void publishDonationCollected(Donation donation) {
        DonationCollectedEvent event = new DonationCollectedEvent(
                UUID.randomUUID(),
                RabbitMQConfig.ROUTING_DONATION_COLLECTED,
                Instant.now(),
                donation.getId(),
                donation.getBagCode(),
                donation.getAppointment().getId(),
                donation.getDonorId(),
                donation.getSiteId(),
                donation.getCampaignId(),
                donation.getBloodGroup(),
                donation.getVolumeMl()
        );

        try {
            rabbitTemplate.convertAndSend(
                    RabbitMQConfig.EXCHANGE_NAME,
                    RabbitMQConfig.ROUTING_DONATION_COLLECTED,
                    event
            );
            log.info("Événement RabbitMQ publié: {} (donationId={})", RabbitMQConfig.ROUTING_DONATION_COLLECTED, donation.getId());
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponible, événement {} non publié (donationId={}): {}",
                    RabbitMQConfig.ROUTING_DONATION_COLLECTED, donation.getId(), ex.getMessage());
        }
    }
}