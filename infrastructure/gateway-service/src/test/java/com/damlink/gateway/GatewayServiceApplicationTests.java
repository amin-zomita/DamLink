package com.damlink.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Sécurité de la Gateway sans Keycloak : le décodeur de jetons est simulé.
 * Une route /api/v1/** sans jeton doit renvoyer 401 ; l'Actuator reste public.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayServiceApplicationTests {

    @Autowired
    private WebTestClient webTestClient;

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
}
