package com.damlink.geo.messaging.consumer;

import com.damlink.geo.config.RabbitMQConfig;
import com.damlink.geo.domain.ProcessedEvent;
import com.damlink.geo.messaging.event.DonorSnapshotPayload;
import com.damlink.geo.messaging.event.EventEnvelope;
import com.damlink.geo.repository.ProcessedEventRepository;
import com.damlink.geo.service.DonorLocationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * donor.registered (MS1) → upsert de DonorLocation (contrat §7.2) ; bloodGroup obligatoire.
 * Idempotence par eventId dans la même transaction ; champ obligatoire absent → INVALID_EVENT_PAYLOAD,
 * 3 tentatives puis DLQ.
 */
@Component
public class DonorRegisteredConsumer {

    private static final Logger log = LoggerFactory.getLogger(DonorRegisteredConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final DonorLocationService donorLocationService;
    private final Clock clock;

    public DonorRegisteredConsumer(ProcessedEventRepository processedEvents, DonorLocationService donorLocationService,
                                Clock clock) {
        this.processedEvents = processedEvents;
        this.donorLocationService = donorLocationService;
        this.clock = clock;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_DONOR_REGISTERED)
    @Transactional
    public void onDonorRegistered(EventEnvelope<DonorSnapshotPayload> event) {
        log.info("Evenement recu {} {}", event.type(), event.eventId());
        if (processedEvents.existsById(event.eventId())) {
            log.info("Evenement {} deja traite : ignore", event.eventId());
            return;
        }
        donorLocationService.applySnapshot(RabbitMQConfig.RK_DONOR_REGISTERED, event.payload(), true);
        processedEvents.save(new ProcessedEvent(event.eventId(), RabbitMQConfig.RK_DONOR_REGISTERED, Instant.now(clock)));
    }
}
