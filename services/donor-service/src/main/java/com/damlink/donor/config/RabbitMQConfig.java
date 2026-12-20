package com.damlink.donor.config;

import com.damlink.donor.messaging.event.EventTypes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Topologie RabbitMQ (guide §12.1, annexe A7). L'exchange topic et la DLX sont déclarés par
 * tous les services (déclaration idempotente). donor-service déclare une file durable par
 * événement consommé (donation.collected, bag.rejected), chacune avec sa file .dlq liée à la DLX.
 * Les 3 tentatives puis le rejet sans remise en file viennent de spring.rabbitmq.listener.simple.*.
 * transfusion.reaction.reported n'est pas consommé : l'événement ne permet pas de retrouver le
 * donneur et un consommateur n'appelle aucun service (contrat §4.2).
 */
@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "damlink.events";
    public static final String DLX = "damlink.events.dlx";

    public static final String Q_BAG_REJECTED = "donor-service." + EventTypes.BAG_REJECTED;
    public static final String Q_DONATION_COLLECTED = "donor-service." + EventTypes.DONATION_COLLECTED;
    public static final String DLQ_SUFFIX = ".dlq";

    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX, true, false);
    }

    /** JSON avec l'ObjectMapper de Spring Boot (dates ISO-8601, modules Java 8). */
    @Bean
    MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    // --- bag.rejected (MS3) ---

    @Bean
    Queue bagRejectedQueue() {
        return consumerQueue(Q_BAG_REJECTED);
    }

    @Bean
    Queue bagRejectedDlq() {
        return QueueBuilder.durable(Q_BAG_REJECTED + DLQ_SUFFIX).build();
    }

    @Bean
    Binding bagRejectedBinding() {
        return BindingBuilder.bind(bagRejectedQueue()).to(eventsExchange()).with(EventTypes.BAG_REJECTED);
    }

    @Bean
    Binding bagRejectedDlqBinding() {
        return BindingBuilder.bind(bagRejectedDlq()).to(deadLetterExchange()).with(Q_BAG_REJECTED + DLQ_SUFFIX);
    }

    // --- donation.collected (MS2) ---

    @Bean
    Queue donationCollectedQueue() {
        return consumerQueue(Q_DONATION_COLLECTED);
    }

    @Bean
    Queue donationCollectedDlq() {
        return QueueBuilder.durable(Q_DONATION_COLLECTED + DLQ_SUFFIX).build();
    }

    @Bean
    Binding donationCollectedBinding() {
        return BindingBuilder.bind(donationCollectedQueue()).to(eventsExchange()).with(EventTypes.DONATION_COLLECTED);
    }

    @Bean
    Binding donationCollectedDlqBinding() {
        return BindingBuilder.bind(donationCollectedDlq()).to(deadLetterExchange())
                .with(Q_DONATION_COLLECTED + DLQ_SUFFIX);
    }

    private static Queue consumerQueue(String name) {
        return QueueBuilder.durable(name)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", name + DLQ_SUFFIX)
                .build();
    }
}
