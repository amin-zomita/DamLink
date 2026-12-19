package com.damlink.gateway;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;
import java.util.Map;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Sécurité et routes de la Gateway sans Keycloak ni Eureka : le décodeur de jetons est simulé.
 * Profil "test" : application-test.properties surcharge src/main sans le masquer (guide §13.2).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GatewayServiceApplicationTests {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private RouteLocator routeLocator;

    @MockitoBean
    private ReactiveJwtDecoder jwtDecoder;

    @Test
    void contextLoads() {
    }

    @Test
    void apiWithoutToken_returns401() {
        webTestClient.get().uri("/api/v1/units")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /** Aucune règle de rôle sur l'API : un jeton valide passe la sécurité, puis 404 faute de route. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/complaints", "/api/v1/feedbacks"})
    void removedQualityPaths_withToken_return404(String path) {
        assertThat(statusWithRole(path, "DONOR")).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health", "/actuator/info"})
    void actuatorHealthAndInfo_arePublic(String path) {
        webTestClient.get().uri(path)
                .exchange()
                .expectStatus().isOk();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/gateway/routes", "/actuator/metrics"})
    void protectedActuator_withoutToken_returns401(String path) {
        webTestClient.get().uri(path)
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT"})
    void protectedActuator_withOtherRole_returns403(String role) {
        assertThat(statusWithRole("/actuator/gateway/routes", role)).isEqualTo(403);
        assertThat(statusWithRole("/actuator/metrics", role)).isEqualTo(403);
    }

    /** Jeton valide sans realm_access : aucun rôle, donc 403 et non une erreur du convertisseur. */
    @Test
    void protectedActuator_withoutRealmRoles_returns403() {
        assertThat(statusWithClaims("/actuator/gateway/routes", Map.of("sub", "user-1"))).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/gateway/routes", "/actuator/metrics"})
    void protectedActuator_withAdmin_returns200(String path) {
        assertThat(statusWithRole(path, "ADMIN")).isEqualTo(200);
    }

    /** Les 7 routes de src/main/resources/application.properties sont chargées en test. */
    @Test
    void allRoutesAreLoaded() {
        List<String> ids = routeLocator.getRoutes().map(Route::getId).collectList().block();

        assertThat(ids).containsExactlyInAnyOrder(
                "donor-service", "collection-service", "lab-service", "stock-service",
                "transfusion-service", "geo-service", "template-service");
    }

    /** Chaque chemin exposé par un service est routé vers ce service, et vers lui seul. */
    @ParameterizedTest
    @CsvSource({
            "/api/v1/donors, donor-service",
            "/api/v1/donors/me/eligibility, donor-service",
            "/api/v1/donors/1/deferrals, donor-service",
            "/api/v1/campaigns, collection-service",
            "/api/v1/sites, collection-service",
            "/api/v1/sites/1/slots, collection-service",
            "/api/v1/slots, collection-service",
            "/api/v1/appointments/1/status, collection-service",
            "/api/v1/donations, collection-service",
            "/api/v1/analyses/1/decision, lab-service",
            "/api/v1/units/summary, stock-service",
            "/api/v1/units/DL-2026-900001/movements, stock-service",
            "/api/v1/orders/1/status, stock-service",
            "/api/v1/centers, stock-service",
            "/api/v1/hospitals/1, transfusion-service",
            "/api/v1/patients/1/transfusions, transfusion-service",
            "/api/v1/transfusions/1/reactions, transfusion-service",
            "/api/v1/transfusions/units/DL-2026-900001/trace, transfusion-service",
            "/api/v1/geo/alerts/me, geo-service",
            "/api/v1/geo/donors/nearby, geo-service"
    })
    void pathIsRoutedToItsOwnerOnly(String path, String expectedRoute) {
        assertThat(matchingRoutes(path)).containsExactly(expectedRoute);
    }

    /** Préfixe inconnu, et anciens chemins de MS6 (service retiré du périmètre). */
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/unknown", "/api/v1/complaints", "/api/v1/complaints/1",
            "/api/v1/feedbacks", "/api/v1/feedbacks/1"})
    void pathWithoutOwner_hasNoRoute(String path) {
        assertThat(matchingRoutes(path)).isEmpty();
    }

    private int statusWithRole(String path, String role) {
        return statusWithClaims(path, Map.of("sub", "user-1", "realm_access", Map.of("roles", List.of(role))));
    }

    /** Vrai Jwt rendu par le décodeur simulé : le convertisseur de rôles est réellement exécuté. */
    private int statusWithClaims(String path, Map<String, Object> claims) {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .claims(c -> c.putAll(claims))
                .build();
        when(jwtDecoder.decode("test-token")).thenReturn(Mono.just(jwt));
        return webTestClient.get().uri(path)
                .headers(headers -> headers.setBearerAuth("test-token"))
                .exchange()
                .returnResult(Void.class)
                .getStatus().value();
    }

    private List<String> matchingRoutes(String path) {
        // Une requête par route : les prédicats posent des attributs sur l'échange.
        return routeLocator.getRoutes()
                .filterWhen(route -> Flux.from(route.getPredicate()
                        .apply(MockServerWebExchange.from(MockServerHttpRequest.get(path)))).next())
                .map(Route::getId)
                .collectList()
                .block();
    }
}
