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

/** Sécurité de /api/v1/campaigns (contrat collection-service §2). */
@ServiceIntegrationTest
class CampaignControllerSecurityTest {

    private static final String BODY = """
            {"title":"Campagne sécurité","description":"Test","startDate":"2026-12-20","endDate":"2026-12-30"}""";

    @Autowired
    private MockMvc mockMvc;

    // POST /campaigns : ADMIN
    @Test
    void createCampaign_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/campaigns").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT"})
    void createCampaign_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(post("/api/v1/campaigns").with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void createCampaign_asAdmin_returns201() throws Exception {
        mockMvc.perform(post("/api/v1/campaigns").with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
    }

    // GET /campaigns : tout utilisateur authentifié. Aucun rôle n'est exclu,
    // donc aucun cas 403 n'est possible : seuls 401 (sans jeton) et 200 sont testés.
    @Test
    void getAllCampaigns_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/campaigns"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT", "ADMIN"})
    void getAllCampaigns_withAnyRole_returns200(String role) throws Exception {
        mockMvc.perform(get("/api/v1/campaigns").with(as(role)))
                .andExpect(status().isOk());
    }
}
