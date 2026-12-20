package com.damlink.collection.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.damlink.collection.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/** Hors profil dev : ni console H2, ni chaîne de sécurité dédiée ; le chemin exige un jeton comme le reste. */
@ServiceIntegrationTest
class H2ConsoleDisabledTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private Environment environment;

    @Test
    void console_isAbsentOutsideDevProfile() throws Exception {
        assertThat(environment.getProperty("spring.h2.console.enabled", Boolean.class, false)).isFalse();
        assertThat(context.containsBean("h2Console")).isFalse();
        assertThat(context.containsBean("h2ConsoleFilterChain")).isFalse();
        mvc.perform(get("/h2-console/")).andExpect(status().isUnauthorized());
        mvc.perform(get("/h2-console/").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNotFound());
    }
}
