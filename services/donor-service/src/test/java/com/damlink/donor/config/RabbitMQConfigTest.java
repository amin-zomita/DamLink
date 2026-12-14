package com.damlink.donor.config;

import com.damlink.donor.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Topologie RabbitMQ (contrat §4.2) : 2 files et leurs DLQ, aucune file pour la réaction transfusionnelle. */
@ServiceIntegrationTest
class RabbitMQConfigTest {

    @Autowired
    private List<Queue> queues;
    @Autowired
    private List<Binding> bindings;
    @Value("${spring.rabbitmq.listener.simple.retry.enabled}")
    private boolean retryEnabled;
    @Value("${spring.rabbitmq.listener.simple.retry.max-attempts}")
    private int maxAttempts;
    @Value("${spring.rabbitmq.listener.simple.default-requeue-rejected}")
    private boolean requeueRejected;

    @Test
    void declaresExactlyTwoQueuesWithTheirDlq() {
        assertThat(queues).extracting(Queue::getName).containsExactlyInAnyOrder(
                "donor-service.donation.collected", "donor-service.donation.collected.dlq",
                "donor-service.bag.rejected", "donor-service.bag.rejected.dlq");
        assertThat(queues).allMatch(Queue::isDurable);
        assertThat(queues).filteredOn(q -> !q.getName().endsWith(".dlq")).allSatisfy(q ->
                assertThat(q.getArguments())
                        .containsEntry("x-dead-letter-exchange", "damlink.events.dlx")
                        .containsEntry("x-dead-letter-routing-key", q.getName() + ".dlq"));
        assertThat(bindings)
                .extracting(b -> b.getExchange() + " " + b.getRoutingKey() + " " + b.getDestination())
                .containsExactlyInAnyOrder(
                        "damlink.events donation.collected donor-service.donation.collected",
                        "damlink.events bag.rejected donor-service.bag.rejected",
                        "damlink.events.dlx donor-service.donation.collected.dlq donor-service.donation.collected.dlq",
                        "damlink.events.dlx donor-service.bag.rejected.dlq donor-service.bag.rejected.dlq");
    }

    @Test
    void threeAttemptsThenDlq() {
        assertThat(retryEnabled).isTrue();
        assertThat(maxAttempts).isEqualTo(3);
        assertThat(requeueRejected).isFalse();
    }
}
