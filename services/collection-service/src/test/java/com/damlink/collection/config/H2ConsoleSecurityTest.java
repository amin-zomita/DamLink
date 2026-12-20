package com.damlink.collection.config;

import com.damlink.collection.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * En profil dev, la chaîne H2 existe, mais l'API reste protégée par le jeton.
 * Profils {"dev","test"} : "test" en dernier pour qu'il surcharge "dev" (base en mémoire,
 * pas de Config Server ni d'Eureka). Ce contexte est distinct de celui des autres tests
 * (profils différents) : une base mémoire dédiée évite que son create-drop et les données
 * de démonstration (DataInitializer, actif en dev) touchent la base "testdb" partagée.
 */
@ServiceIntegrationTest
@ActiveProfiles({"dev", "test"})
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:devtestdb;MODE=MySQL;DB_CLOSE_DELAY=-1")
class H2ConsoleSecurityTest {

    @Autowired MockMvc mvc;
    @Autowired Environment environment;
    @Autowired(required = false) SecurityFilterChain h2ConsoleFilterChain;

    @Test
    void devProfile_isActive_andDatabaseStaysInMemory() {
        assertThat(environment.getActiveProfiles()).containsExactly("dev", "test");
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:");
        assertThat(environment.getProperty("spring.h2.console.enabled")).isEqualTo("true");
    }

    @Test
    void h2ConsoleChain_existsInDevProfile() {
        assertThat(h2ConsoleFilterChain).isNotNull();
    }

    @Test
    void api_stillRequiresAToken_inDevProfile() throws Exception {
        mvc.perform(get("/api/v1/campaigns")).andExpect(status().isUnauthorized());
    }

    @Test
    void h2ConsolePath_isNotBlockedBySecurity() throws Exception {
        mvc.perform(get("/h2-console/")).andExpect(result -> {
            int code = result.getResponse().getStatus();
            if (code == 401 || code == 403) {
                throw new AssertionError("/h2-console ne doit pas être bloquée par la sécurité, statut " + code);
            }
        });
    }
}
