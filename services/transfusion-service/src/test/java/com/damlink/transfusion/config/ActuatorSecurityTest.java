package com.damlink.transfusion.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.damlink.transfusion.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Actuator (décision du 18/12/2026) : health et info publics, metrics réservé au rôle ADMIN. */
@ServiceIntegrationTest
class ActuatorSecurityTest {

    private static final String METRICS = "/actuator/metrics";

    @Autowired
    private MockMvc mvc;

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    /** 503 possible : RabbitMQ n'est pas démarré pendant les tests. */
    @Test
    void health_isPublic() throws Exception {
        int status = mvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus();
        assertThat(status).isIn(200, 503);
    }

    @Test
    void info_isPublic() throws Exception {
        mvc.perform(get("/actuator/info")).andExpect(status().isOk());
    }

    @Test
    void metrics_withoutToken_returns401() throws Exception {
        mvc.perform(get(METRICS)).andExpect(status().isUnauthorized());
        mvc.perform(get(METRICS + "/jvm.memory.used")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT"})
    void metrics_withoutAdminRole_returns403(String role) throws Exception {
        mvc.perform(get(METRICS).with(as(role))).andExpect(status().isForbidden());
    }

    @Test
    void metrics_asAdmin_returns200() throws Exception {
        mvc.perform(get(METRICS).with(as("ADMIN"))).andExpect(status().isOk());
        mvc.perform(get(METRICS + "/jvm.memory.used").with(as("ADMIN"))).andExpect(status().isOk());
    }
}
