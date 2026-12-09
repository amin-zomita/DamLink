package com.damlink.lab.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** En profil dev, la chaîne H2 existe, mais l'API reste protégée par le jeton. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class H2ConsoleSecurityTest {

    @Autowired MockMvc mvc;
    @Autowired(required = false) org.springframework.security.web.SecurityFilterChain h2ConsoleFilterChain;
    @MockitoBean JwtDecoder jwtDecoder;
    @MockitoBean RabbitTemplate rabbitTemplate;

    @Test
    void h2ConsoleChain_existsInDevProfile() {
        assertThat(h2ConsoleFilterChain).isNotNull();
    }

    @Test
    void api_stillRequiresAToken_inDevProfile() throws Exception {
        mvc.perform(get("/api/v1/analyses")).andExpect(status().isUnauthorized());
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
