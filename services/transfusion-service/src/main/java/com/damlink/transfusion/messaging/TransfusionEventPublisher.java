package com.damlink.transfusion.messaging;

import com.damlink.transfusion.config.RabbitMQConfig;
import com.damlink.transfusion.entity.AdverseReaction;
import com.damlink.transfusion.entity.Transfusion;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class TransfusionEventPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final ApplicationEventPublisher applicationEventPublisher;

    public void publishTransfusionRecorded(Transfusion transfusion) {
        Long patientId = transfusion.getPatient() != null ? transfusion.getPatient().getId() : null;
        var payload = new TransfusionRecordedEvent(
                transfusion.getId(), transfusion.getUnitCode(), transfusion.getHospitalId(), patientId
        );
        applicationEventPublisher.publishEvent(
                DamlinkEventEnvelope.of(RabbitMQConfig.RK_TRANSFUSION_RECORDED, payload)
        );
    }

    public void publishReactionReported(AdverseReaction reaction) {
        Transfusion t = reaction.getTransfusion();
        var payload = new ReactionReportedEvent(
                reaction.getId(),
                t != null ? t.getId() : null,
                t != null ? t.getUnitCode() : null,
                t != null ? t.getHospitalId() : null,
                reaction.getSeverity(),
                reaction.getReactionType()
        );
        applicationEventPublisher.publishEvent(
                DamlinkEventEnvelope.of(RabbitMQConfig.RK_REACTION_REPORTED, payload)
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDamlinkEvent(DamlinkEventEnvelope<?> envelope) {
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, envelope.type(), envelope);
        log.info("Événement RabbitMQ publié [{}] (id={})", envelope.type(), envelope.eventId());
    }
}
