package com.damlink.stock.config;

import com.damlink.stock.messaging.event.EventTypes;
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
 * tous les services (déclaration idempotente). stock-service déclare une file durable par
 * événement consommé (stock-service.bag.qualified, stock-service.transfusion.recorded), chacune
 * avec x-dead-letter-exchange = damlink.events.dlx et sa file .dlq liée à la DLX.
 * Les 3 tentatives (1 s, 2 s, 4 s) puis le rejet sans remise en file viennent de
 * config-repo/application.properties (spring.rabbitmq.listener.simple.retry.*,
 * default-requeue-rejected=false) : le message rejeté part en DLQ.
 */
@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "damlink.events";
    public static final String DLX = "damlink.events.dlx";

    public static final String Q_BAG_QUALIFIED = "stock-service." + EventTypes.BAG_QUALIFIED;
    public static final String Q_TRANSFUSION_RECORDED = "stock-service." + EventTypes.TRANSFUSION_RECORDED;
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

    // --- bag.qualified (MS3) ---

    @Bean
    Queue bagQualifiedQueue() {
        return consumerQueue(Q_BAG_QUALIFIED);
    }

    @Bean
    Queue bagQualifiedDlq() {
        return QueueBuilder.durable(Q_BAG_QUALIFIED + DLQ_SUFFIX).build();
    }

    @Bean
    Binding bagQualifiedBinding() {
        return BindingBuilder.bind(bagQualifiedQueue()).to(eventsExchange()).with(EventTypes.BAG_QUALIFIED);
    }

    @Bean
    Binding bagQualifiedDlqBinding() {
        return BindingBuilder.bind(bagQualifiedDlq()).to(deadLetterExchange()).with(Q_BAG_QUALIFIED + DLQ_SUFFIX);
    }

    // --- transfusion.recorded (MS5) ---

    @Bean
    Queue transfusionRecordedQueue() {
        return consumerQueue(Q_TRANSFUSION_RECORDED);
    }

    @Bean
    Queue transfusionRecordedDlq() {
        return QueueBuilder.durable(Q_TRANSFUSION_RECORDED + DLQ_SUFFIX).build();
    }

    @Bean
    Binding transfusionRecordedBinding() {
        return BindingBuilder.bind(transfusionRecordedQueue()).to(eventsExchange()).with(EventTypes.TRANSFUSION_RECORDED);
    }

    @Bean
    Binding transfusionRecordedDlqBinding() {
        return BindingBuilder.bind(transfusionRecordedDlq()).to(deadLetterExchange())
                .with(Q_TRANSFUSION_RECORDED + DLQ_SUFFIX);
    }

    private static Queue consumerQueue(String name) {
        return QueueBuilder.durable(name)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", name + DLQ_SUFFIX)
                .build();
    }
}
