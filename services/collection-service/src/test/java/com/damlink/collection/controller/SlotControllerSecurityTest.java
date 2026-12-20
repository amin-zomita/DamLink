package com.damlink.collection.controller;

import com.damlink.collection.entity.Slot;
import com.damlink.collection.repository.CollectionSiteRepository;
import com.damlink.collection.repository.SlotRepository;
import com.damlink.collection.support.SecurityTestSupport;
import com.damlink.collection.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static com.damlink.collection.support.SecurityTestSupport.as;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sécurité de POST /api/v1/slots et GET /api/v1/sites/{id}/slots (contrat collection-service §2). */
@ServiceIntegrationTest
class SlotControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CollectionSiteRepository siteRepository;

    @Autowired
    private SlotRepository slotRepository;

    private Slot slot;

    @BeforeEach
    void createSlot() {
        slot = SecurityTestSupport.newSlot(siteRepository, slotRepository, 2);
    }

    private String body() {
        return """
                {"siteId":%d,"slotDate":"%s","startTime":"14:00:00","endTime":"15:00:00","capacity":3}"""
                .formatted(slot.getSite().getId(), LocalDate.now().plusDays(3));
    }

    // POST /slots : COLLECTION_AGENT, ADMIN
    @Test
    void createSlot_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/slots").contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT"})
    void createSlot_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(post("/api/v1/slots").with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "ADMIN"})
    void createSlot_withAllowedRole_returns201(String role) throws Exception {
        mockMvc.perform(post("/api/v1/slots").with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isCreated());
    }

    // GET /sites/{id}/slots : tout utilisateur authentifié. Aucun rôle n'est exclu,
    // donc aucun cas 403 n'est possible : seuls 401 (sans jeton) et 200 sont testés.
    @Test
    void getSlots_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/sites/{id}/slots", slot.getSite().getId())
                        .param("date", slot.getSlotDate().toString()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT", "ADMIN"})
    void getSlots_withAnyRole_returns200(String role) throws Exception {
        mockMvc.perform(get("/api/v1/sites/{id}/slots", slot.getSite().getId())
                        .param("date", slot.getSlotDate().toString())
                        .with(as(role)))
                .andExpect(status().isOk());
    }
}
