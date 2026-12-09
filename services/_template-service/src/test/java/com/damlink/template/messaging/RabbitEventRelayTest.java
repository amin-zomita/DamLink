package com.damlink.template.messaging;

import com.damlink.template.dto.CreateSampleRequest;
import com.damlink.template.messaging.event.EventEnvelope;
import com.damlink.template.messaging.event.SampleCreatedPayload;
import com.damlink.template.service.SampleService;
import com.damlink.template.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Publication après commit (guide §12.4) : RabbitTemplate est le mock de @ServiceIntegrationTest. */
@ServiceIntegrationTest
class RabbitEventRelayTest {

    @Autowired
    private SampleService sampleService;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void create_committed_publishesSampleCreatedOnce() {
        var created = sampleService.create(new CreateSampleRequest("publie", null));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, times(1)).convertAndSend(eq("damlink.events"),
                eq("template.sample.created"), event.capture());
        EventEnvelope<?> envelope = (EventEnvelope<?>) event.getValue();
        assertThat(envelope.source()).isEqualTo("template-service");
        assertThat(envelope.payload()).isEqualTo(new SampleCreatedPayload(created.id(), "publie"));
    }

    @Test
    void create_rolledBack_publishesNothing() {
        transactionTemplate.executeWithoutResult(status -> {
            sampleService.create(new CreateSampleRequest("annule", null));
            status.setRollbackOnly();
        });

        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }
}
