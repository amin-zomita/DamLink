package com.damlink.lab.messaging.consumer;

import com.damlink.lab.config.RabbitMQConfig;
import com.damlink.lab.domain.ProcessedEvent;
import com.damlink.lab.messaging.event.EventEnvelope;
import com.damlink.lab.messaging.event.TransfusionReactionPayload;
import com.damlink.lab.repository.ProcessedEventRepository;
import com.damlink.lab.service.AnalysisService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Component
public class TransfusionReactionConsumer {

    private static final Logger log = LoggerFactory.getLogger(TransfusionReactionConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final AnalysisService analysisService;

    public TransfusionReactionConsumer(ProcessedEventRepository processedEvents, AnalysisService analysisService) {
        this.processedEvents = processedEvents;
        this.analysisService = analysisService;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_REACTION_REPORTED)
    @Transactional
    public void onReactionReported(EventEnvelope<TransfusionReactionPayload> event) {
        if (processedEvents.existsById(event.eventId())) {
            log.info("Événement {} déjà traité, ignoré", event.eventId());
            return;
        }
        analysisService.requestReview(event.payload());
        processedEvents.save(new ProcessedEvent(event.eventId(), event.type(), Instant.now()));
    }
}
