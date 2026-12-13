package com.damlink.transfusion.feign;

import com.damlink.transfusion.entity.Patient;
import com.damlink.transfusion.enums.BloodGroup;
import com.damlink.transfusion.messaging.DamlinkEventEnvelope;
import com.damlink.transfusion.messaging.TransfusionRecordedEvent;
import com.damlink.transfusion.repository.PatientRepository;
import com.damlink.transfusion.support.TestJwts;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Preuve réelle du client stock-service : un faux MS4 (HttpServer du JDK, port aléatoire) reçoit
 * l'appel Feign, circuit breaker OpenFeign activé. Vérifie le relais du jeton, la traduction des
 * erreurs distantes (404, 401/403, panne) et la publication de transfusion.recorded après commit.
 */
@SpringBootTest(properties = {
        "spring.cloud.openfeign.circuitbreaker.enabled=true",
        "spring.datasource.url=jdbc:h2:mem:transfusion-feign-it;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class StockClientIntegrationTest {

    private static final String TOKEN = "test-token-hospital1";

    /** Réponse que renverra le faux MS4 : statut + corps JSON. */
    private static final AtomicReference<Integer> STUB_STATUS = new AtomicReference<>(200);
    private static final AtomicReference<String> STUB_BODY = new AtomicReference<>("{}");
    private static final AtomicReference<String> RECEIVED_AUTH = new AtomicReference<>();
    private static final AtomicReference<String> RECEIVED_PATH = new AtomicReference<>();

    private static HttpServer server;
    private static int port;

    @DynamicPropertySource
    static void stockServiceUrl(DynamicPropertyRegistry registry) throws IOException {
        startServer(0);
        registry.add("spring.cloud.openfeign.client.config.stock-service.url", () -> "http://localhost:" + port);
    }

    private static void startServer(int requestedPort) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", requestedPort), 0);
        server.createContext("/", exchange -> {
            RECEIVED_AUTH.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            RECEIVED_PATH.set(exchange.getRequestURI().getPath());
            byte[] body = STUB_BODY.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
            exchange.sendResponseHeaders(STUB_STATUS.get(), body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private MessageConverter messageConverter;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    private Long patientId;

    @BeforeEach
    void setUp() {
        RECEIVED_AUTH.set(null);
        RECEIVED_PATH.set(null);
        when(jwtDecoder.decode(TOKEN)).thenReturn(TestJwts.jwt(TOKEN, "hospital1", "HOSPITAL", 1L));
        Patient patient = patientRepository.save(Patient.builder()
                .anonymousCode("PAT-IT-" + UUID.randomUUID())
                .bloodGroup(BloodGroup.A_POS)
                .birthYear(1985)
                .hospitalId(1L)
                .build());
        patientId = patient.getId();
    }

    /** JSON exact du contrat MS4 §3 (UnitResponse complet, champs inconnus du DTO compris). */
    private static String unitJson(String code, String status, long deliveredTo, String expiryDate, boolean expired) {
        return """
                { "id": 3, "code": "%s", "donationId": 9003, "bloodGroup": "O_POS", "productType": "RED_CELLS",
                  "collectedAt": "2026-12-01T08:30:00Z", "qualifiedAt": "2026-12-02T10:00:00Z", "expiryDate": "%s",
                  "expired": %s, "status": "%s", "centerId": 1, "centerCode": "CNTS-TUNIS", "deliveredToHospitalId": %d,
                  "updatedAt": "2026-12-08T14:00:00Z" }
                """.formatted(code, expiryDate, expired, status, deliveredTo);
    }

    private ResultActions postTransfusion(String unitCode) throws Exception {
        String body = """
                { "patientId": %d, "unitCode": "%s", "nurseName": "Amira Ben Ali", "notes": "RAS" }
                """.formatted(patientId, unitCode);
        return mockMvc.perform(post("/api/v1/transfusions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void stub(int status, String body) {
        STUB_STATUS.set(status);
        STUB_BODY.set(body);
    }

    @Test
    @Order(1)
    @SuppressWarnings("unchecked")
    void successRelaysTokenReadsContractJsonAndPublishesAfterCommit() throws Exception {
        String code = "DL-2026-900003";
        stub(200, unitJson(code, "DELIVERED", 1L, LocalDate.now().plusDays(30).toString(), false));

        postTransfusion(code)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.unitCode").value(code))
                .andExpect(jsonPath("$.hospitalId").value(1));

        // Le faux MS4 a reçu exactement l'en-tête Authorization de l'appelant (circuit breaker OpenFeign actif).
        assertThat(RECEIVED_AUTH.get()).isEqualTo("Bearer " + TOKEN);
        assertThat(RECEIVED_PATH.get()).isEqualTo("/api/v1/units/" + code);

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq("damlink.events"), eq("transfusion.recorded"), captor.capture());
        DamlinkEventEnvelope<TransfusionRecordedEvent> envelope = (DamlinkEventEnvelope<TransfusionRecordedEvent>) captor.getValue();
        assertThat(envelope.type()).isEqualTo("transfusion.recorded");
        assertThat(envelope.version()).isEqualTo(1);
        assertThat(envelope.source()).isEqualTo("transfusion-service");
        assertThat(envelope.eventId()).isNotBlank();
        assertThat(envelope.occurredAt()).isNotNull();
        assertThat(envelope.payload().transfusionId()).isNotNull();
        assertThat(envelope.payload().unitCode()).isEqualTo(code);
        assertThat(envelope.payload().hospitalId()).isEqualTo(1L);
        assertThat(envelope.payload().transfusedAt()).isNotNull();
    }

    @Test
    @Order(2)
    void remote401IsRelayedAs401() throws Exception {
        stub(401, "{}");
        postTransfusion("DL-401")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REMOTE_ACCESS_DENIED"));
        assertThat(RECEIVED_AUTH.get()).isEqualTo("Bearer " + TOKEN);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @Order(3)
    void remote403IsRelayedAs403() throws Exception {
        stub(403, "{}");
        postTransfusion("DL-403")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REMOTE_ACCESS_DENIED"));
    }

    @Test
    @Order(4)
    void remote404BecomesUnitNotFound() throws Exception {
        stub(404, "{\"code\":\"UNIT_NOT_FOUND\"}");
        postTransfusion("DL-404")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("UNIT_NOT_FOUND"));
    }

    @Test
    @Order(5)
    void remote500BecomesServiceUnavailable() throws Exception {
        stub(500, "{}");
        postTransfusion("DL-500")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("STOCK_SERVICE_UNAVAILABLE"));
    }

    @Test
    @Order(6)
    void unitDeliveredToOtherHospitalGives409() throws Exception {
        stub(200, unitJson("DL-OTHER", "DELIVERED", 2L, LocalDate.now().plusDays(30).toString(), false));
        postTransfusion("DL-OTHER")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UNIT_NOT_AVAILABLE_FOR_HOSPITAL"));
    }

    @Test
    @Order(7)
    void expiredUnitGives409() throws Exception {
        stub(200, unitJson("DL-EXP", "DELIVERED", 1L, LocalDate.now().plusDays(30).toString(), true));
        postTransfusion("DL-EXP")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UNIT_EXPIRED"));
    }

    @Test
    @Order(8)
    void envelopeIsSerializedWithIsoDates() {
        Instant at = Instant.parse("2026-12-13T10:00:00Z");
        var envelope = new DamlinkEventEnvelope<>("evt-1", "transfusion.recorded", 1, at, "transfusion-service",
                new TransfusionRecordedEvent(10L, "DL-2026-900003", 1L, at));
        Message message = messageConverter.toMessage(envelope, new MessageProperties());
        String json = new String(message.getBody(), StandardCharsets.UTF_8);
        assertThat(json)
                .contains("\"occurredAt\":\"2026-12-13T10:00:00Z\"")
                .contains("\"transfusedAt\":\"2026-12-13T10:00:00Z\"")
                .contains("\"transfusionId\":10");
    }

    /** Dernier test : faux MS4 arrêté (connexion refusée) -> 503 ; le serveur est relancé sur le même port. */
    @Test
    @Order(100)
    void connectionRefusedBecomesServiceUnavailable() throws Exception {
        int previousPort = port;
        server.stop(0);
        try {
            postTransfusion("DL-DOWN")
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("STOCK_SERVICE_UNAVAILABLE"));
        } finally {
            startServer(previousPort);
        }
    }
}
