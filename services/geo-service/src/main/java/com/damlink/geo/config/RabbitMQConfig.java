package com.damlink.geo.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Topologie RabbitMQ (guide §12.1, annexe A7, contrat §7). L'exchange topic et la DLX sont déclarés
 * par tous les services (déclaration idempotente). MS7 déclare une file durable par événement
 * consommé, &lt;service&gt;.&lt;événement&gt;, avec sa DLQ &lt;file&gt;.dlq liée à damlink.events.dlx.
 * Aucune publication en v1 (contrat §6).
 */
@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "damlink.events";
    public static final String DLX = "damlink.events.dlx";

    public static final String RK_STOCK_LEVEL_CRITICAL = "stock.level.critical";
    public static final String RK_DONOR_REGISTERED = "donor.registered";
    public static final String RK_DONOR_UPDATED = "donor.updated";
    public static final String RK_DONOR_ELIGIBILITY_CHANGED = "donor.eligibility.changed";

    public static final String Q_STOCK_LEVEL_CRITICAL = "geo-service." + RK_STOCK_LEVEL_CRITICAL;
    public static final String Q_DONOR_REGISTERED = "geo-service." + RK_DONOR_REGISTERED;
    public static final String Q_DONOR_UPDATED = "geo-service." + RK_DONOR_UPDATED;
    public static final String Q_DONOR_ELIGIBILITY_CHANGED = "geo-service." + RK_DONOR_ELIGIBILITY_CHANGED;

    /** File → clé de routage des événements consommés. */
    private static final Map<String, String> CONSUMED = Map.of(
            Q_STOCK_LEVEL_CRITICAL, RK_STOCK_LEVEL_CRITICAL,
            Q_DONOR_REGISTERED, RK_DONOR_REGISTERED,
            Q_DONOR_UPDATED, RK_DONOR_UPDATED,
            Q_DONOR_ELIGIBILITY_CHANGED, RK_DONOR_ELIGIBILITY_CHANGED);

    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX, true, false);
    }

    /** JSON avec l'ObjectMapper de Spring Boot (dates ISO-8601, modules Java 8, champs inconnus ignorés). */
    @Bean
    MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    /** Pour chaque événement consommé : file durable + DLQ + liaison à l'exchange + liaison de la DLQ à la DLX. */
    @Bean
    Declarables consumedQueues(TopicExchange eventsExchange, DirectExchange deadLetterExchange) {
        List<Declarable> declarables = new ArrayList<>();
        CONSUMED.forEach((queueName, routingKey) -> {
            String dlqName = queueName + ".dlq";
            Queue queue = QueueBuilder.durable(queueName)
                    .withArgument("x-dead-letter-exchange", DLX)
                    .withArgument("x-dead-letter-routing-key", dlqName)
                    .build();
            Queue dlq = QueueBuilder.durable(dlqName).build();
            declarables.add(queue);
            declarables.add(dlq);
            declarables.add(BindingBuilder.bind(queue).to(eventsExchange).with(routingKey));
            declarables.add(BindingBuilder.bind(dlq).to(deadLetterExchange).with(dlqName));
        });
        return new Declarables(declarables);
    }
}
