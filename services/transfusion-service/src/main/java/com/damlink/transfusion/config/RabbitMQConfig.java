package com.damlink.transfusion.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE_NAME = "damlink.events";
    public static final String RK_TRANSFUSION_RECORDED = "transfusion.recorded";
    public static final String RK_REACTION_REPORTED = "transfusion.reaction.reported";

    @Bean
    public TopicExchange damlinkEventsExchange() {
        return new TopicExchange(EXCHANGE_NAME, true, false);
    }

    /** JSON avec l'ObjectMapper de Spring Boot : dates ISO-8601 (occurredAt, transfusedAt), pas de timestamps numériques. */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter jsonMessageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter);
        return template;
    }
}