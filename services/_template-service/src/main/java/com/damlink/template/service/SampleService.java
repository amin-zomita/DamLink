package com.damlink.template.service;

import com.damlink.template.domain.Sample;
import com.damlink.template.dto.CreateSampleRequest;
import com.damlink.template.dto.SampleResponse;
import com.damlink.template.exception.BusinessRuleException;
import com.damlink.template.exception.ResourceNotFoundException;
import com.damlink.template.mapper.SampleMapper;
import com.damlink.template.messaging.EventPublisher;
import com.damlink.template.messaging.event.EventEnvelope;
import com.damlink.template.messaging.event.PingPayload;
import com.damlink.template.messaging.event.SampleCreatedPayload;
import com.damlink.template.repository.SampleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Règles métier et transactions du domaine d'exemple. */
@Service
public class SampleService {

    public static final String SAMPLE_CREATED = "template.sample.created";

    private static final Logger log = LoggerFactory.getLogger(SampleService.class);

    private final SampleRepository sampleRepository;
    private final EventPublisher eventPublisher;
    private final String source;

    public SampleService(SampleRepository sampleRepository, EventPublisher eventPublisher,
                         @Value("${spring.application.name}") String source) {
        this.sampleRepository = sampleRepository;
        this.eventPublisher = eventPublisher;
        this.source = source;
    }

    @Transactional(readOnly = true)
    public List<SampleResponse> findAll() {
        return sampleRepository.findAll().stream().map(SampleMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public SampleResponse findById(Long id) {
        return sampleRepository.findById(id)
                .map(SampleMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Sample " + id + " introuvable"));
    }

    /** Crée un Sample et publie template.sample.created, envoyé à RabbitMQ après le commit. */
    @Transactional
    public SampleResponse create(CreateSampleRequest request) {
        Sample saved = sampleRepository.save(SampleMapper.toEntity(request));
        eventPublisher.publish(EventEnvelope.of(SAMPLE_CREATED, source,
                new SampleCreatedPayload(saved.getId(), saved.getName())));
        log.info("Sample {} cree", saved.getId());
        return SampleMapper.toResponse(saved);
    }

    /** Traitement de l'événement template.pinged : appelé par le consommateur, dans sa transaction. */
    @Transactional
    public SampleResponse recordPing(PingPayload payload) {
        if (payload == null || payload.message() == null || payload.message().isBlank()) {
            throw new BusinessRuleException("INVALID_PING", "Le message du ping est vide");
        }
        Sample saved = sampleRepository.save(new Sample("ping: " + payload.message(), null));
        log.info("Ping enregistre : Sample {}", saved.getId());
        return SampleMapper.toResponse(saved);
    }
}
