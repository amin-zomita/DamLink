package com.damlink.template.messaging;

import com.damlink.template.messaging.event.EventEnvelope;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Publication après commit (guide §12.4) : le service appelle publish(...) DANS sa transaction ;
 * l'événement Spring est retenu, puis envoyé à RabbitMQ par {@link RabbitEventRelay} seulement
 * si la transaction est validée.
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
