package com.damlink.template.messaging;

import com.damlink.template.config.RabbitMQConfig;
import com.damlink.template.messaging.event.EventEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envoie à RabbitMQ les événements publiés par {@link EventPublisher}, après le commit.
 * Clé de routage = type de l'événement. Si RabbitMQ est arrêté, l'échec est journalisé
 * (limite assumée, pas de pattern Outbox : guide §12.4).
 */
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
            log.info("Evenement publie {} {}", event.type(), event.eventId());
        } catch (AmqpException ex) {
            log.error("Echec de publication {} {} : {}", event.type(), event.eventId(), ex.getMessage());
        }
    }
}
