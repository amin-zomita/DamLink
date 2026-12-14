package com.damlink.lab.messaging;

import com.damlink.lab.config.DataInitializer;
import com.damlink.lab.config.RabbitMQConfig;
import com.damlink.lab.domain.Analysis;
import com.damlink.lab.domain.TestOutcome;
import com.damlink.lab.dto.CreateAnalysisRequest;
import com.damlink.lab.dto.Decision;
import com.damlink.lab.dto.DecisionRequest;
import com.damlink.lab.dto.ResultsRequest;
import com.damlink.lab.repository.AnalysisRepository;
import com.damlink.lab.service.AnalysisService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * Contrat producteur MS3 -> consommateur MS4 : le JSON réellement publié pour bag.qualified est relu
 * avec les records recopiés du contrat stock-service §7, sans tolérer de champ inconnu.
 */
@SpringBootTest
class BagQualifiedContractTest {

    // ---- Copie du contrat MS4 (stock-service, messaging/event) : ne pas remplacer par les classes de MS3 ----
    enum BloodGroup { A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG }

    enum ProductType { RED_CELLS, PLASMA, PLATELETS }

    record BagQualifiedPayload(String bagCode, Long donationId, BloodGroup bloodGroup, ProductType productType,
                               Instant collectedAt, Instant qualifiedAt, LocalDate expiryDate,
                               Long storageCenterId) {
    }

    record EventEnvelope<T>(UUID eventId, String type, int version, Instant occurredAt, String source, T payload) {
    }

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-08T09:10:00Z");

    @Autowired AnalysisService service;
    @Autowired AnalysisRepository repository;
    @Autowired Jackson2JsonMessageConverter converter;
    @Autowired ObjectMapper objectMapper;
    @MockitoBean RabbitTemplate rabbitTemplate;
    @MockitoBean JwtDecoder jwtDecoder;

    @BeforeEach
    void cleanDatabase() {
        repository.deleteAll();
    }

    @Test
    void publishedJson_isReadByTheStockServiceRecord() throws Exception {
        Long id = service.create(new CreateAnalysisRequest("DL-2026-001000", 42L, 7L,
                com.damlink.lab.domain.BloodGroup.O_NEG, COLLECTED_AT)).id();
        service.recordResults(id, new ResultsRequest(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("14.0"), com.damlink.lab.domain.BloodGroup.O_NEG));
        service.decide(id, new DecisionRequest(Decision.QUALIFIED, null));

        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE), eq("bag.qualified"), sent.capture());
        Message message = converter.toMessage(sent.getValue(), new MessageProperties());

        JsonNode payload = objectMapper.readTree(message.getBody()).get("payload");
        assertThat(payload.fieldNames()).toIterable().containsExactlyInAnyOrder("bagCode", "donationId", "bloodGroup",
                "productType", "collectedAt", "qualifiedAt", "expiryDate");
        assertThat(payload.get("collectedAt").textValue()).isEqualTo("2026-12-08T09:10:00Z");
        assertThat(payload.get("expiryDate").textValue()).isEqualTo("2027-01-19");
        assertThat(payload.get("qualifiedAt").isTextual()).isTrue();

        EventEnvelope<BagQualifiedPayload> event = objectMapper.copy()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .readValue(message.getBody(), new TypeReference<EventEnvelope<BagQualifiedPayload>>() { });
        assertThat(event.eventId()).isNotNull();
        assertThat(event.type()).isEqualTo("bag.qualified");
        assertThat(event.source()).isEqualTo("lab-service");
        assertThat(event.payload().bagCode()).isEqualTo("DL-2026-001000");
        assertThat(event.payload().donationId()).isEqualTo(42L);
        assertThat(event.payload().bloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(event.payload().productType()).isEqualTo(ProductType.RED_CELLS);
        assertThat(event.payload().collectedAt()).isEqualTo(COLLECTED_AT);
        assertThat(event.payload().qualifiedAt()).isNotNull();
        assertThat(event.payload().expiryDate()).isEqualTo(LocalDate.of(2027, 1, 19));
        assertThat(event.payload().storageCenterId()).isNull();
    }

    @Test
    void demoAnalyses_allHaveACollectionDate() {
        new DataInitializer(repository).run();

        assertThat(repository.findAll()).hasSize(4)
                .allSatisfy(a -> assertThat(a.getCollectedAt()).isBefore(a.getCreatedAt()))
                .extracting(Analysis::getBagCode).allMatch(code -> code.matches("^DL-2026-00000[1-4]$"));
    }
}
