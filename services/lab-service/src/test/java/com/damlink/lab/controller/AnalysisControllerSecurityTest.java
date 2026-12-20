package com.damlink.lab.controller;

import com.damlink.lab.domain.Analysis;
import com.damlink.lab.domain.BloodGroup;
import com.damlink.lab.domain.TestOutcome;
import com.damlink.lab.domain.TestResult;
import com.damlink.lab.repository.AnalysisRepository;
import com.damlink.lab.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Matrice de sécurité de AnalysisController (contrat lab-service §2) : pour chaque endpoint,
 * 401 sans jeton, 403 avec un mauvais rôle, 2xx avec le bon rôle.
 * <p>
 * MS3 n'a pas de contrôle de propriété : les analyses ne sont rattachées ni à un donneur
 * connecté (sub) ni à un hôpital (hospital_id) ; le rôle LAB_TECHNICIAN (et ADMIN pour la
 * création manuelle) suffit, conformément au contrat.
 * <p>
 * Les corps envoyés sont valides : la validation (@Valid) a lieu avant @PreAuthorize, un corps
 * invalide donnerait 400 au lieu de 403.
 */
@ServiceIntegrationTest
class AnalysisControllerSecurityTest {

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-08T09:10:00Z");
    private static final String RESULTS_OK = """
            {"hiv":"NEGATIVE","hbv":"NEGATIVE","hcv":"NEGATIVE","syphilis":"NEGATIVE","hemoglobin":14.2,"confirmedBloodGroup":"O_NEG"}""";
    private static final String DECISION_OK = "{\"decision\":\"QUALIFIED\"}";

    @Autowired MockMvc mvc;
    @Autowired AnalysisRepository repository;

    /** Analyse en attente, sans résultats. */
    Long pendingId;
    /** Analyse en attente avec résultats négatifs : prête à être décidée. */
    Long readyId;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        pendingId = repository.save(new Analysis("DL-2026-000061", 61L, 61L, BloodGroup.O_NEG, COLLECTED_AT)).getId();
        Analysis ready = new Analysis("DL-2026-000062", 62L, 62L, BloodGroup.O_NEG, COLLECTED_AT);
        ready.recordResults(new TestResult(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("14.2")), BloodGroup.O_NEG);
        readyId = repository.save(ready).getId();
    }

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static String createBody(String bagCode) {
        return "{\"bagCode\":\"" + bagCode + "\",\"donationId\":70,\"donorId\":70,\"bloodGroup\":\"A_POS\","
                + "\"collectedAt\":\"2026-12-08T09:10:00Z\"}";
    }

    private MockHttpServletRequestBuilder listRequest() {
        return get("/api/v1/analyses");
    }

    private MockHttpServletRequestBuilder getRequest() {
        return get("/api/v1/analyses/{id}", pendingId);
    }

    private MockHttpServletRequestBuilder createRequest(String bagCode) {
        return post("/api/v1/analyses").contentType(APPLICATION_JSON).content(createBody(bagCode));
    }

    private MockHttpServletRequestBuilder resultsRequest() {
        return put("/api/v1/analyses/{id}/results", pendingId).contentType(APPLICATION_JSON).content(RESULTS_OK);
    }

    private MockHttpServletRequestBuilder decisionRequest() {
        return patch("/api/v1/analyses/{id}/decision", readyId).contentType(APPLICATION_JSON).content(DECISION_OK);
    }

    // ---------- GET /api/v1/analyses ----------

    @Test
    void list_withoutToken_returns401() throws Exception {
        mvc.perform(listRequest()).andExpect(status().isUnauthorized());
    }

    @Test
    void list_withWrongRole_returns403() throws Exception {
        mvc.perform(listRequest().with(as("DONOR"))).andExpect(status().isForbidden());
        mvc.perform(listRequest().with(as("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void list_asLabTechnician_returns200() throws Exception {
        mvc.perform(listRequest().with(as("LAB_TECHNICIAN"))).andExpect(status().isOk());
    }

    // ---------- GET /api/v1/analyses/{id} ----------

    @Test
    void get_withoutToken_returns401() throws Exception {
        mvc.perform(getRequest()).andExpect(status().isUnauthorized());
    }

    @Test
    void get_withWrongRole_returns403() throws Exception {
        mvc.perform(getRequest().with(as("DONOR"))).andExpect(status().isForbidden());
        mvc.perform(getRequest().with(as("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void get_asLabTechnician_returns200() throws Exception {
        mvc.perform(getRequest().with(as("LAB_TECHNICIAN"))).andExpect(status().isOk());
    }

    // ---------- POST /api/v1/analyses ----------

    @Test
    void create_withoutToken_returns401() throws Exception {
        mvc.perform(createRequest("DL-2026-000071")).andExpect(status().isUnauthorized());
    }

    @Test
    void create_withWrongRole_returns403() throws Exception {
        mvc.perform(createRequest("DL-2026-000071").with(as("DONOR"))).andExpect(status().isForbidden());
        mvc.perform(createRequest("DL-2026-000071").with(as("STOCK_MANAGER"))).andExpect(status().isForbidden());
    }

    @Test
    void create_asLabTechnician_returns201() throws Exception {
        mvc.perform(createRequest("DL-2026-000072").with(as("LAB_TECHNICIAN"))).andExpect(status().isCreated());
    }

    @Test
    void create_asAdmin_returns201() throws Exception {
        mvc.perform(createRequest("DL-2026-000073").with(as("ADMIN"))).andExpect(status().isCreated());
    }

    // ---------- PUT /api/v1/analyses/{id}/results ----------

    @Test
    void results_withoutToken_returns401() throws Exception {
        mvc.perform(resultsRequest()).andExpect(status().isUnauthorized());
    }

    @Test
    void results_withWrongRole_returns403() throws Exception {
        mvc.perform(resultsRequest().with(as("DONOR"))).andExpect(status().isForbidden());
        mvc.perform(resultsRequest().with(as("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void results_asLabTechnician_returns200() throws Exception {
        mvc.perform(resultsRequest().with(as("LAB_TECHNICIAN"))).andExpect(status().isOk());
    }

    // ---------- PATCH /api/v1/analyses/{id}/decision ----------

    @Test
    void decision_withoutToken_returns401() throws Exception {
        mvc.perform(decisionRequest()).andExpect(status().isUnauthorized());
    }

    @Test
    void decision_withWrongRole_returns403() throws Exception {
        mvc.perform(decisionRequest().with(as("DONOR"))).andExpect(status().isForbidden());
        mvc.perform(decisionRequest().with(as("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void decision_asLabTechnician_returns200() throws Exception {
        mvc.perform(decisionRequest().with(as("LAB_TECHNICIAN"))).andExpect(status().isOk());
    }
}
