package com.damlink.collection.controller;

import com.damlink.collection.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static com.damlink.collection.support.SecurityTestSupport.as;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sécurité de /api/v1/sites (contrat collection-service §2). */
@ServiceIntegrationTest
class SiteControllerSecurityTest {

    private static final String BODY = """
            {"name":"Site sécurité","address":"1 rue Test","city":"Tunis"}""";

    @Autowired
    private MockMvc mockMvc;

    // POST /sites : ADMIN
    @Test
    void createSite_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/sites").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT"})
    void createSite_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(post("/api/v1/sites").with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void createSite_asAdmin_returns201() throws Exception {
        mockMvc.perform(post("/api/v1/sites").with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
    }

    // GET /sites : tout utilisateur authentifié. Aucun rôle n'est exclu,
    // donc aucun cas 403 n'est possible : seuls 401 (sans jeton) et 200 sont testés.
    @Test
    void getAllSites_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/sites"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT", "ADMIN"})
    void getAllSites_withAnyRole_returns200(String role) throws Exception {
        mockMvc.perform(get("/api/v1/sites").with(as(role)))
                .andExpect(status().isOk());
    }
}
