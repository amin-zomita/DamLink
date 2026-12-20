package com.damlink.lab.messaging;

import com.damlink.lab.messaging.event.EventEnvelope;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Le service appelle publish() dans sa transaction. L'envoi réel à RabbitMQ n'a lieu
 * qu'après le commit (voir RabbitEventRelay) : on ne publie jamais un fait non enregistré.
 */
@Component
public class EventPublisher {

    private final ApplicationEventPublisher springEvents;

    public EventPublisher(ApplicationEventPublisher springEvents) {
        this.springEvents = springEvents;
    }

    public void publish(EventEnvelope<?> event) {
        springEvents.publishEvent(event);
    }
}
