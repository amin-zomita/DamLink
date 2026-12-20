package com.damlink.template.messaging.consumer;

import com.damlink.template.config.RabbitMQConfig;
import com.damlink.template.domain.ProcessedEvent;
import com.damlink.template.messaging.event.EventEnvelope;
import com.damlink.template.messaging.event.PingPayload;
import com.damlink.template.repository.ProcessedEventRepository;
import com.damlink.template.service.SampleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Consommateur d'exemple de template.pinged (guide §12.4, annexe A7) :
 * désérialise, vérifie l'idempotence, délègue au service. Aucun appel Feign (règle d'or 5).
 * Une exception fait échouer la transaction : 3 tentatives, puis le message part en DLQ.
 */
@Component
public class TemplatePingedConsumer {

    private static final Logger log = LoggerFactory.getLogger(TemplatePingedConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final SampleService sampleService;

    public TemplatePingedConsumer(ProcessedEventRepository processedEvents, SampleService sampleService) {
        this.processedEvents = processedEvents;
        this.sampleService = sampleService;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_TEMPLATE_PINGED)
    @Transactional
    public void onTemplatePinged(EventEnvelope<PingPayload> event) {
        log.info("Evenement recu {} {}", event.type(), event.eventId());
        if (processedEvents.existsById(event.eventId())) {
            log.info("Evenement {} deja traite : ignore", event.eventId());
            return;
        }
        sampleService.recordPing(event.payload());
        processedEvents.save(new ProcessedEvent(event.eventId(), event.type(), Instant.now()));
    }
}
