package com.damlink.geo.messaging.consumer;

import com.damlink.geo.config.RabbitMQConfig;
import com.damlink.geo.domain.ProcessedEvent;
import com.damlink.geo.messaging.event.EventEnvelope;
import com.damlink.geo.messaging.event.StockLevelCriticalPayload;
import com.damlink.geo.repository.ProcessedEventRepository;
import com.damlink.geo.service.AlertService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * stock.level.critical (MS4) → alerte d'urgence (contrat §7.1). Idempotence par eventId dans la même
 * transaction que le traitement ; champ obligatoire absent → INVALID_EVENT_PAYLOAD, 3 tentatives puis DLQ.
 */
@Component
public class StockLevelCriticalConsumer {

    private static final Logger log = LoggerFactory.getLogger(StockLevelCriticalConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final AlertService alertService;
    private final Clock clock;

    public StockLevelCriticalConsumer(ProcessedEventRepository processedEvents, AlertService alertService, Clock clock) {
        this.processedEvents = processedEvents;
        this.alertService = alertService;
        this.clock = clock;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_STOCK_LEVEL_CRITICAL)
    @Transactional
    public void onStockLevelCritical(EventEnvelope<StockLevelCriticalPayload> event) {
        log.info("Evenement recu {} {}", event.type(), event.eventId());
        if (processedEvents.existsById(event.eventId())) {
            log.info("Evenement {} deja traite : ignore", event.eventId());
            return;
        }
        alertService.onStockCritical(event.eventId(), event.payload());
        processedEvents.save(new ProcessedEvent(event.eventId(), RabbitMQConfig.RK_STOCK_LEVEL_CRITICAL, Instant.now(clock)));
    }
}
