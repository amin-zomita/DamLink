package com.damlink.stock.messaging.consumer;

import com.damlink.stock.config.RabbitMQConfig;
import com.damlink.stock.domain.ProcessedEvent;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.ResourceNotFoundException;
import com.damlink.stock.messaging.event.BagQualifiedPayload;
import com.damlink.stock.messaging.event.EventEnvelope;
import com.damlink.stock.messaging.event.EventTypes;
import com.damlink.stock.repository.ProcessedEventRepository;
import com.damlink.stock.service.QualifiedUnitCommand;
import com.damlink.stock.service.StockClock;
import com.damlink.stock.service.UnitService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Consommateur de bag.qualified (contrat §7) : entrée en stock de la poche qualifiée, puis niveau
 * réévalué (réarmement possible du seuil). Idempotent par eventId (processed_events, même
 * transaction). Aucun appel à un autre service (règle d'or 5).
 * <ul>
 *   <li>bagCode déjà connu : ignoré (WARN dans UnitService), eventId enregistré ;</li>
 *   <li>payload incomplet, centre inconnu ou inactif : AmqpRejectAndDontRequeueException -> DLQ ;</li>
 *   <li>autre exception : 3 tentatives (1 s, 2 s, 4 s) puis DLQ (réglage du Config Server).</li>
 * </ul>
 */
@Component
public class BagQualifiedConsumer {

    /** Acteur des mouvements ENTRY créés par ce consommateur. */
    public static final String ACTOR = "event:" + EventTypes.BAG_QUALIFIED;

    private static final Logger log = LoggerFactory.getLogger(BagQualifiedConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final UnitService unitService;
    private final StockClock stockClock;

    public BagQualifiedConsumer(ProcessedEventRepository processedEvents, UnitService unitService,
                                StockClock stockClock) {
        this.processedEvents = processedEvents;
        this.unitService = unitService;
        this.stockClock = stockClock;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_BAG_QUALIFIED)
    @Transactional
    public void onBagQualified(EventEnvelope<BagQualifiedPayload> event) {
        if (event == null || event.eventId() == null) {
            throw new AmqpRejectAndDontRequeueException("bag.qualified refuse : enveloppe sans eventId");
        }
        if (processedEvents.existsById(event.eventId())) {
            log.debug("Evenement {} {} deja traite : ignore", event.type(), event.eventId());
            return;
        }
        BagQualifiedPayload payload = event.payload();
        validate(event, payload);
        try {
            unitService.addQualifiedUnit(new QualifiedUnitCommand(payload.bagCode(), payload.donationId(),
                    payload.bloodGroup(), payload.productType(), payload.collectedAt(), payload.qualifiedAt(),
                    payload.expiryDate(), payload.storageCenterId()), ACTOR);
        } catch (ResourceNotFoundException | BusinessRuleException ex) {
            throw new AmqpRejectAndDontRequeueException("bag.qualified " + event.eventId() + " refuse (poche "
                    + payload.bagCode() + ") : " + ex.getMessage(), ex);
        }
        processedEvents.save(new ProcessedEvent(event.eventId(), EventTypes.BAG_QUALIFIED, stockClock.now()));
        log.info("Evenement {} {} traite (poche {})", EventTypes.BAG_QUALIFIED, event.eventId(), payload.bagCode());
    }

    private static void validate(EventEnvelope<BagQualifiedPayload> event, BagQualifiedPayload payload) {
        if (payload == null) {
            throw new AmqpRejectAndDontRequeueException("bag.qualified " + event.eventId() + " refuse : payload absent");
        }
        List<String> missing = new ArrayList<>();
        if (payload.bagCode() == null || payload.bagCode().isBlank()) {
            missing.add("bagCode");
        }
        if (payload.donationId() == null) {
            missing.add("donationId");
        }
        if (payload.bloodGroup() == null) {
            missing.add("bloodGroup");
        }
        if (payload.collectedAt() == null) {
            missing.add("collectedAt");
        }
        if (payload.qualifiedAt() == null) {
            missing.add("qualifiedAt");
        }
        if (!missing.isEmpty()) {
            throw new AmqpRejectAndDontRequeueException("bag.qualified " + event.eventId()
                    + " refuse : champs obligatoires absents " + missing);
        }
    }
}
