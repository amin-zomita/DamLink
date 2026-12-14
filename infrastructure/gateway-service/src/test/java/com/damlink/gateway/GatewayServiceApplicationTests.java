package com.damlink.gateway;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;

import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;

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

    @Test
    void actuatorHealth_isPublic() {
        webTestClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();
    }

    /** Les 8 routes de src/main/resources/application.properties sont chargées en test. */
    @Test
    void allRoutesAreLoaded() {
        List<String> ids = routeLocator.getRoutes().map(Route::getId).collectList().block();

        assertThat(ids).containsExactlyInAnyOrder(
                "donor-service", "collection-service", "lab-service", "stock-service",
                "transfusion-service", "quality-service", "geo-service", "template-service");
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

    @Test
    void unknownPrefix_hasNoRoute() {
        assertThat(matchingRoutes("/api/v1/unknown")).isEmpty();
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
