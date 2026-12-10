package com.damlink.stock.messaging.consumer;

import com.damlink.stock.config.RabbitMQConfig;
import com.damlink.stock.domain.ProcessedEvent;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.ResourceNotFoundException;
import com.damlink.stock.messaging.event.EventEnvelope;
import com.damlink.stock.messaging.event.EventTypes;
import com.damlink.stock.messaging.event.TransfusionRecordedPayload;
import com.damlink.stock.repository.ProcessedEventRepository;
import com.damlink.stock.service.StockClock;
import com.damlink.stock.service.UnitService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consommateur de transfusion.recorded (contrat §7) : unité DELIVERED -> TRANSFUSED, mouvement
 * TRANSFUSION (acteur event:transfusion.recorded). Idempotent par eventId (processed_events, même
 * transaction). Aucun appel à un autre service (règle d'or 5).
 * <ul>
 *   <li>unité déjà TRANSFUSED : sans effet, eventId enregistré ;</li>
 *   <li>payload incomplet, unité inconnue, autre hôpital que deliveredToHospitalId, autre statut :
 *       AmqpRejectAndDontRequeueException -> DLQ.</li>
 * </ul>
 */
@Component
public class TransfusionRecordedConsumer {

    /** Acteur des mouvements TRANSFUSION créés par ce consommateur. */
    public static final String ACTOR = "event:" + EventTypes.TRANSFUSION_RECORDED;

    private static final Logger log = LoggerFactory.getLogger(TransfusionRecordedConsumer.class);

    private final ProcessedEventRepository processedEvents;
    private final UnitService unitService;
    private final StockClock stockClock;

    public TransfusionRecordedConsumer(ProcessedEventRepository processedEvents, UnitService unitService,
                                       StockClock stockClock) {
        this.processedEvents = processedEvents;
        this.unitService = unitService;
        this.stockClock = stockClock;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_TRANSFUSION_RECORDED)
    @Transactional
    public void onTransfusionRecorded(EventEnvelope<TransfusionRecordedPayload> event) {
        if (event == null || event.eventId() == null) {
            throw new AmqpRejectAndDontRequeueException("transfusion.recorded refuse : enveloppe sans eventId");
        }
        if (processedEvents.existsById(event.eventId())) {
            log.debug("Evenement {} {} deja traite : ignore", event.type(), event.eventId());
            return;
        }
        TransfusionRecordedPayload payload = event.payload();
        if (payload == null || payload.unitCode() == null || payload.unitCode().isBlank()
                || payload.hospitalId() == null || payload.transfusionId() == null) {
            throw new AmqpRejectAndDontRequeueException("transfusion.recorded " + event.eventId()
                    + " refuse : payload incomplet (transfusionId, unitCode et hospitalId obligatoires)");
        }
        try {
            unitService.recordTransfusion(payload.unitCode(), payload.hospitalId(), payload.transfusionId(), ACTOR);
        } catch (ResourceNotFoundException | BusinessRuleException ex) {
            throw new AmqpRejectAndDontRequeueException("transfusion.recorded " + event.eventId() + " refuse (unite "
                    + payload.unitCode() + ", hopital " + payload.hospitalId() + ") : " + ex.getMessage(), ex);
        }
        processedEvents.save(new ProcessedEvent(event.eventId(), EventTypes.TRANSFUSION_RECORDED, stockClock.now()));
        log.info("Evenement {} {} traite (unite {})", EventTypes.TRANSFUSION_RECORDED, event.eventId(),
                payload.unitCode());
    }
}
