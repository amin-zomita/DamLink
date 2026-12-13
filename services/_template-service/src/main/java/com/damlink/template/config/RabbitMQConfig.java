package com.damlink.template.config;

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
 * tous les services (déclaration idempotente). Chaque service déclare ensuite une file par
 * événement consommé, nommée &lt;service&gt;.&lt;événement&gt;, avec sa DLQ.
 */
@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "damlink.events";
    public static final String DLX = "damlink.events.dlx";

    /** File d'exemple du modèle : à remplacer par les files des événements consommés. */
    public static final String Q_TEMPLATE_PINGED = "template-service.template.pinged";
    public static final String RK_TEMPLATE_PINGED = "template.pinged";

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

    @Bean
    Queue templatePingedQueue() {
        return QueueBuilder.durable(Q_TEMPLATE_PINGED)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", Q_TEMPLATE_PINGED + ".dlq")
                .build();
    }

    @Bean
    Queue templatePingedDlq() {
        return QueueBuilder.durable(Q_TEMPLATE_PINGED + ".dlq").build();
    }

    @Bean
    Binding templatePingedBinding() {
        return BindingBuilder.bind(templatePingedQueue()).to(eventsExchange()).with(RK_TEMPLATE_PINGED);
    }

    @Bean
    Binding templatePingedDlqBinding() {
        return BindingBuilder.bind(templatePingedDlq()).to(deadLetterExchange()).with(Q_TEMPLATE_PINGED + ".dlq");
    }
}
