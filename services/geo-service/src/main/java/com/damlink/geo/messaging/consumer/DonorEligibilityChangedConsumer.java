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
 * donor.eligibility.changed (MS1) → upsert de DonorLocation (contrat §7.2) ; bloodGroup toléré absent (valeur connue conservée ; donneur inconnu sans groupe → acquitté sans effet).
 * Idempotence par eventId dans la même transaction ; champ obligatoire absent → INVALID_EVENT_PAYLOAD,
 * 3 tentatives puis DLQ.
 */
@Component
public class DonorEligibilityChangedConsumer {

    private static final Logger log = LoggerFactory.getLogger(DonorEligibilityChangedConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final DonorLocationService donorLocationService;
    private final Clock clock;

    public DonorEligibilityChangedConsumer(ProcessedEventRepository processedEvents, DonorLocationService donorLocationService,
                                Clock clock) {
        this.processedEvents = processedEvents;
        this.donorLocationService = donorLocationService;
        this.clock = clock;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_DONOR_ELIGIBILITY_CHANGED)
    @Transactional
    public void onDonorEligibilityChanged(EventEnvelope<DonorSnapshotPayload> event) {
        log.info("Evenement recu {} {}", event.type(), event.eventId());
        if (processedEvents.existsById(event.eventId())) {
            log.info("Evenement {} deja traite : ignore", event.eventId());
            return;
        }
        donorLocationService.applySnapshot(RabbitMQConfig.RK_DONOR_ELIGIBILITY_CHANGED, event.payload(), false);
        processedEvents.save(new ProcessedEvent(event.eventId(), RabbitMQConfig.RK_DONOR_ELIGIBILITY_CHANGED, Instant.now(clock)));
    }
}
