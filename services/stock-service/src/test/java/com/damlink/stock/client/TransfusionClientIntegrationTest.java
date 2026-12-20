package com.damlink.stock.client;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.repository.HospitalOrderRepository;
import com.damlink.stock.support.DbFixture;
import com.damlink.stock.support.ServiceIntegrationTest;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Appel Feign réel vers un faux MS5 (HttpServer local, port aléatoire) : POST /api/v1/orders par un
 * HOSPITAL avec damlink.stock.hospital-verification.enabled=true et le circuit breaker d'OpenFeign activé
 * comme dans config-repo/application.properties. Prouve le relais du jeton et les codes du contrat §5/§8.
 * Le jeton passe par le vrai filtre Bearer (JwtDecoder simulé), pas par jwt() : l'en-tête Authorization
 * existe donc bien dans la requête et peut être relayé.
 */
@ServiceIntegrationTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TransfusionClientIntegrationTest {

    private static final String ORDERS = "/api/v1/orders";
    private static final String TOKEN = "jeton-de-test";

    private static HttpServer server;
    private static volatile int responseStatus;
    private static volatile String responseBody;
    private static volatile String receivedAuthorization;
    private static volatile String receivedPath;
    private static volatile int calls;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private JwtDecoder jwtDecoder;
    @Autowired
    private HospitalOrderRepository orderRepository;

    private StorageCenter center;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        startServer();
        int port = server.getAddress().getPort();
        registry.add("spring.cloud.openfeign.client.config.transfusion-service.url", () -> "http://localhost:" + port);
        registry.add("damlink.stock.hospital-verification.enabled", () -> "true");
        // Valeurs communes de config-repo/application.properties (Config Server désactivé en test)
        registry.add("spring.cloud.openfeign.circuitbreaker.enabled", () -> "true");
        registry.add("spring.cloud.openfeign.client.config.default.connect-timeout", () -> "2000");
        registry.add("spring.cloud.openfeign.client.config.default.read-timeout", () -> "3000");
        registry.add("resilience4j.timelimiter.configs.default.timeout-duration", () -> "4s");
        // Base H2 distincte : ce contexte (propriétés différentes) ne touche pas au schéma des autres tests
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:feigndb;MODE=MySQL;DB_CLOSE_DELAY=-1");
    }

    private static void startServer() throws IOException {
        if (server != null) {
            return;
        }
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            calls++;
            receivedPath = exchange.getRequestURI().getPath();
            receivedAuthorization = exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION);
            byte[] body = responseBody == null ? new byte[0] : responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add(HttpHeaders.CONTENT_TYPE, "application/json");
            exchange.sendResponseHeaders(responseStatus, body.length == 0 ? -1 : body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @BeforeEach
    void setUp() {
        DbFixture db = new DbFixture(context);
        db.clear();
        center = db.center("CNTS-TUNIS", true);
        db.available(center, BloodGroup.O_NEG, 20);
        db.available(center, BloodGroup.O_NEG, 9);
        calls = 0;
        receivedAuthorization = null;
        receivedPath = null;
        // Jeton HOSPITAL décodé par le JwtDecoder simulé : rôles de realm et claim hospital_id comme Keycloak
        Jwt jwt = Jwt.withTokenValue(TOKEN)
                .header("alg", "none")
                .subject("hospital-sub-1")
                .claim("preferred_username", "hospital1")
                .claim("hospital_id", 1L)
                .claim("realm_access", Map.of("roles", List.of("HOSPITAL")))
                .build();
        when(jwtDecoder.decode(TOKEN)).thenReturn(jwt);
    }

    private static void ms5Responds(int status, String body) {
        responseStatus = status;
        responseBody = body;
    }

    private String order() {
        return "{\"bloodGroup\":\"O_NEG\",\"productType\":\"RED_CELLS\",\"quantity\":1,\"urgency\":\"URGENT\","
                + "\"centerId\":" + center.getId() + "}";
    }

    @Test
    @Order(1)
    void activeHospital_returns201_andTokenIsRelayedToMs5() throws Exception {
        ms5Responds(200, "{\"id\":1,\"name\":\"CHU Charles Nicolle\",\"active\":true,\"city\":\"Tunis\"}");

        mvc.perform(post(ORDERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(APPLICATION_JSON).content(order()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hospitalId").value(1));

        assertThat(calls).isEqualTo(1);
        assertThat(receivedPath).isEqualTo("/api/v1/hospitals/1");
        assertThat(receivedAuthorization).isEqualTo("Bearer " + TOKEN);
        assertThat(orderRepository.count()).isEqualTo(1);
    }

    @Test
    @Order(2)
    void inactiveHospital_returns409HospitalInactive() throws Exception {
        ms5Responds(200, "{\"id\":1,\"name\":\"CHU Charles Nicolle\",\"active\":false}");

        mvc.perform(post(ORDERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(APPLICATION_JSON).content(order()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HOSPITAL_INACTIVE"));
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @Order(3)
    void ms5NotFound_returns409HospitalNotFound() throws Exception {
        ms5Responds(404, "{\"code\":\"NOT_FOUND\"}");

        mvc.perform(post(ORDERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(APPLICATION_JSON).content(order()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HOSPITAL_NOT_FOUND"));
        assertThat(receivedAuthorization).isEqualTo("Bearer " + TOKEN);
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @Order(4)
    void ms5Forbidden_isRelayedAs403_neverAs503() throws Exception {
        ms5Responds(403, "");

        mvc.perform(post(ORDERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(APPLICATION_JSON).content(order()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REMOTE_ACCESS_DENIED"));
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @Order(5)
    void ms5Unauthorized_isRelayedAs401() throws Exception {
        ms5Responds(401, "");

        mvc.perform(post(ORDERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(APPLICATION_JSON).content(order()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REMOTE_ACCESS_DENIED"));
    }

    @Test
    @Order(6)
    void ms5BadRequestOrConflict_isRelayedWithItsCode_neverAs503() throws Exception {
        for (int status : new int[] {400, 409}) {
            ms5Responds(status, "{\"code\":\"REMOTE_CODE_" + status + "\",\"detail\":\"refus\"}");

            mvc.perform(post(ORDERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                            .contentType(APPLICATION_JSON).content(order()))
                    .andExpect(status().is(status))
                    .andExpect(jsonPath("$.code").value("REMOTE_CODE_" + status));
        }
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @Order(7)
    void ms5ServerError_returns503RemoteUnavailable() throws Exception {
        ms5Responds(500, "");

        mvc.perform(post(ORDERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(APPLICATION_JSON).content(order()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("REMOTE_UNAVAILABLE"));
        assertThat(orderRepository.count()).isZero();
    }

    /** Dernier test : le faux MS5 est arrêté (connexion refusée). */
    @Test
    @Order(8)
    void ms5Stopped_returns503RemoteUnavailable() throws Exception {
        server.stop(0);

        mvc.perform(post(ORDERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(APPLICATION_JSON).content(order()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("REMOTE_UNAVAILABLE"));
        assertThat(orderRepository.count()).isZero();
    }
}
