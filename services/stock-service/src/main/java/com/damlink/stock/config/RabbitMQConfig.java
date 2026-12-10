package com.damlink.stock.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.DirectExchange;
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

    // Files des événements consommés (bag.qualified, transfusion.recorded) : ajoutées en S-2 avec leurs consommateurs.
}
