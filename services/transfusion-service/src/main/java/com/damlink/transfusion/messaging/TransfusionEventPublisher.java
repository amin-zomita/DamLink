package com.damlink.transfusion.messaging;

import com.damlink.transfusion.config.RabbitMQConfig;
import com.damlink.transfusion.entity.AdverseReaction;
import com.damlink.transfusion.entity.Transfusion;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class TransfusionEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    public void publishTransfusionRecorded(Transfusion transfusion) {
        TransfusionRecordedEvent event = new TransfusionRecordedEvent(
                UUID.randomUUID().toString(),
                RabbitMQConfig.RK_TRANSFUSION_RECORDED,
                Instant.now(),
                transfusion.getUnitCode(),
                transfusion.getHospitalId(),
                transfusion.getId()
        );
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.RK_TRANSFUSION_RECORDED, event);
        log.info("Événement publié [{}] pour l'unité {}", RabbitMQConfig.RK_TRANSFUSION_RECORDED, transfusion.getUnitCode());
    }

    public void publishReactionReported(AdverseReaction reaction) {
        ReactionReportedEvent event = new ReactionReportedEvent(
                UUID.randomUUID().toString(),
                RabbitMQConfig.RK_REACTION_REPORTED,
                Instant.now(),
                reaction.getTransfusion().getUnitCode(),
                reaction.getTransfusion().getId(),
                reaction.getSeverity(),
                reaction.getReactionType()
        );
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.RK_REACTION_REPORTED, event);
        log.info("Événement publié [{}] pour la transfusion #{}", RabbitMQConfig.RK_REACTION_REPORTED, reaction.getTransfusion().getId());
    }
}