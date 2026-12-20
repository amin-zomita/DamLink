package com.damlink.lab.config;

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

import static com.damlink.lab.messaging.event.EventTypes.DONATION_COLLECTED;
import static com.damlink.lab.messaging.event.EventTypes.TRANSFUSION_REACTION_REPORTED;

/**
 * Exchange topic commun déclaré par tous les services (déclaration identique = sans effet).
 * Une file par événement consommé, avec sa file d'erreurs (DLQ) rattachée à l'exchange DLX.
 */
@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "damlink.events";
    public static final String DLX = "damlink.events.dlx";

    public static final String Q_DONATION_COLLECTED = "lab-service." + DONATION_COLLECTED;
    public static final String Q_REACTION_REPORTED = "lab-service." + TRANSFUSION_REACTION_REPORTED;

    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX, true, false);
    }

    /** ObjectMapper de Spring Boot : gère Instant et UUID, ignore les champs inconnus. */
    @Bean
    MessageConverter jsonConverter(ObjectMapper mapper) {
        return new Jackson2JsonMessageConverter(mapper);
    }

    // ---- donation.collected ----
    @Bean Queue donationCollectedQueue() { return queue(Q_DONATION_COLLECTED); }
    @Bean Queue donationCollectedDlq() { return QueueBuilder.durable(Q_DONATION_COLLECTED + ".dlq").build(); }
    @Bean Binding donationCollectedBinding() {
        return BindingBuilder.bind(donationCollectedQueue()).to(eventsExchange()).with(DONATION_COLLECTED);
    }
    @Bean Binding donationCollectedDlqBinding() {
        return BindingBuilder.bind(donationCollectedDlq()).to(deadLetterExchange()).with(Q_DONATION_COLLECTED + ".dlq");
    }

    // ---- transfusion.reaction.reported ----
    @Bean Queue reactionReportedQueue() { return queue(Q_REACTION_REPORTED); }
    @Bean Queue reactionReportedDlq() { return QueueBuilder.durable(Q_REACTION_REPORTED + ".dlq").build(); }
    @Bean Binding reactionReportedBinding() {
        return BindingBuilder.bind(reactionReportedQueue()).to(eventsExchange()).with(TRANSFUSION_REACTION_REPORTED);
    }
    @Bean Binding reactionReportedDlqBinding() {
        return BindingBuilder.bind(reactionReportedDlq()).to(deadLetterExchange()).with(Q_REACTION_REPORTED + ".dlq");
    }

    private static Queue queue(String name) {
        return QueueBuilder.durable(name)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", name + ".dlq")
                .build();
    }
}
