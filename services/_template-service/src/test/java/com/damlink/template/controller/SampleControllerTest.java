package com.damlink.template.controller;

import com.damlink.template.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ServiceIntegrationTest
class SampleControllerTest {

    private static final String SAMPLES = "/api/v1/template/samples";
    private static final String VALID_SAMPLE = """
            {"name":"echantillon","description":"cree par le test"}""";

    @Autowired
    private MockMvc mvc;

    @Test
    void ping_withoutToken_returns401() throws Exception {
        mvc.perform(get("/api/v1/template/ping"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ping_authenticated_returnsTokenClaimsAndDefaultMessage() throws Exception {
        mvc.perform(get("/api/v1/template/ping")
                        .with(jwt().jwt(j -> j.subject("user-1").claim("preferred_username", "hospital1").claim("hospital_id", 1))
                                .authorities(new SimpleGrantedAuthority("ROLE_HOSPITAL"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sub").value("user-1"))
                .andExpect(jsonPath("$.username").value("hospital1"))
                .andExpect(jsonPath("$.roles[0]").value("HOSPITAL"))
                .andExpect(jsonPath("$.hospitalId").value(1))
                .andExpect(jsonPath("$.message").value("Config Server non joint"));
    }

    @Test
    void create_asDonor_returns403() throws Exception {
        mvc.perform(post(SAMPLES).with(as("DONOR")).contentType(APPLICATION_JSON).content(VALID_SAMPLE))
                .andExpect(status().isForbidden());
    }

    @Test
    void create_asAdmin_returns201WithLocation() throws Exception {
        mvc.perform(post(SAMPLES).with(as("ADMIN")).contentType(APPLICATION_JSON).content(VALID_SAMPLE))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString(SAMPLES + "/")))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("echantillon"));
    }

    @Test
    void create_withBlankName_returns400ValidationError() throws Exception {
        mvc.perform(post(SAMPLES).with(as("ADMIN")).contentType(APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void create_withMalformedJson_returns400MalformedJson() throws Exception {
        mvc.perform(post(SAMPLES).with(as("ADMIN")).contentType(APPLICATION_JSON).content("{\"name\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void findById_unknown_returns404NotFound() throws Exception {
        mvc.perform(get(SAMPLES + "/999").with(as("ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.instance").value(SAMPLES + "/999"));
    }

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
