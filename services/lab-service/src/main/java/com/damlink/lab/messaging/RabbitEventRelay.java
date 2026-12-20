package com.damlink.lab.messaging;

import com.damlink.lab.config.RabbitMQConfig;
import com.damlink.lab.messaging.event.EventEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class RabbitEventRelay {

    private static final Logger log = LoggerFactory.getLogger(RabbitEventRelay.class);

    private final RabbitTemplate rabbitTemplate;

    public RabbitEventRelay(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(EventEnvelope<?> event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE, event.type(), event);
            log.info("Événement publié {} {}", event.type(), event.eventId());
        } catch (AmqpException ex) {
            // Limite assumée (guide 12.4) : pas d'Outbox, l'échec est seulement journalisé.
            log.error("Échec de publication {} {} : {}", event.type(), event.eventId(), ex.getMessage());
        }
    }
}
