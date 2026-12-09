package com.damlink.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;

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
}
