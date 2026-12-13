package com.damlink.stock.messaging;

import com.damlink.stock.messaging.event.EventEnvelope;
import com.damlink.stock.messaging.event.EventTypes;
import com.damlink.stock.messaging.event.StockLevelCriticalPayload;
import com.damlink.stock.service.StockLevelCriticalInfo;
import com.damlink.stock.service.StockLevelNotifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Publication de stock.level.critical (contrat §6) au franchissement vers le bas du seuil.
 * Appelé par StockLevelMonitor DANS la transaction : EventPublisher retient l'événement et
 * RabbitEventRelay ne l'envoie qu'après le commit (rien n'est envoyé si la transaction échoue).
 * occurredAt de l'enveloppe = detectedAt.
 */
@Component
public class EventStockLevelNotifier implements StockLevelNotifier {

    private static final Logger log = LoggerFactory.getLogger(EventStockLevelNotifier.class);

    private final EventPublisher eventPublisher;

    public EventStockLevelNotifier(EventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @Override
    public void onCriticalLevel(StockLevelCriticalInfo info) {
        StockLevelCriticalPayload payload = new StockLevelCriticalPayload(info.centerId(), info.centerName(),
                info.latitude(), info.longitude(), info.bloodGroup(), info.availableUnits(), info.threshold(),
                info.detectedAt());
        EventEnvelope<StockLevelCriticalPayload> event =
                EventEnvelope.of(EventTypes.STOCK_LEVEL_CRITICAL, EventTypes.SOURCE, info.detectedAt(), payload);
        log.warn("Stock critique : centre {} ({}) groupe {} : {} unites, seuil {} ; evenement {} publie apres commit",
                info.centerId(), info.centerName(), info.bloodGroup(), info.availableUnits(), info.threshold(),
                event.eventId());
        eventPublisher.publish(event);
    }
}
