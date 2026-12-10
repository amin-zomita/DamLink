package com.damlink.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** Vérifie que le contexte démarre et que le profil native sert bien les fichiers du dépôt de test. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"native", "test"})
class ConfigServerApplicationTests {

    @Autowired
    private TestRestTemplate rest;

    @Test
    void contextLoads() {
    }

    @Test
    void servesCommonAndServiceSpecificProperties() {
        String body = rest.getForObject("/test-service/default", String.class);

        assertThat(body)
                .contains("test-service.properties")
                .contains("damlink.test.specific")
                .contains("damlink.test.common");
    }
}
