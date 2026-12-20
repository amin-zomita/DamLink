package com.damlink.lab.controller;

import java.time.Instant;
import com.damlink.lab.domain.Analysis;
import com.damlink.lab.domain.BloodGroup;
import com.damlink.lab.repository.AnalysisRepository;
import com.damlink.lab.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ServiceIntegrationTest
class AnalysisControllerTest {

    private static final String RESULTS_OK = """
            {"hiv":"NEGATIVE","hbv":"NEGATIVE","hcv":"NEGATIVE","syphilis":"NEGATIVE","hemoglobin":14.2,"confirmedBloodGroup":"O_NEG"}""";

    @Autowired MockMvc mvc;
    @Autowired AnalysisRepository repository;

    Long analysisId;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        analysisId = repository.save(new Analysis("DL-2026-000051", 1L, 1L, BloodGroup.O_NEG,
                Instant.parse("2026-12-08T09:10:00Z"))).getId();
    }

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    // ---------- 401 / 403 ----------

    @Test
    void list_withoutToken_returns401() throws Exception {
        mvc.perform(get("/api/v1/analyses")).andExpect(status().isUnauthorized());
    }

    @Test
    void list_asDonor_returns403() throws Exception {
        mvc.perform(get("/api/v1/analyses").with(as("DONOR"))).andExpect(status().isForbidden());
    }

    @Test
    void decision_asStockManager_returns403() throws Exception {
        mvc.perform(patch("/api/v1/analyses/{id}/decision", analysisId).with(as("STOCK_MANAGER"))
                .contentType(APPLICATION_JSON).content("{\"decision\":\"QUALIFIED\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void actuatorHealth_isPublic() throws Exception {
        // Public : jamais 401 ni 403. Le statut peut être 503 si un composant (RabbitMQ simulé ici) est DOWN.
        mvc.perform(get("/actuator/health")).andExpect(result -> {
            int code = result.getResponse().getStatus();
            if (code == 401 || code == 403) {
                throw new AssertionError("/actuator/health doit être public, statut " + code);
            }
        });
    }

    // ---------- lecture ----------

    @Test
    void list_filterByStatus_returnsPendingOnly() throws Exception {
        mvc.perform(get("/api/v1/analyses").param("status", "PENDING").with(as("LAB_TECHNICIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].bagCode").value("DL-2026-000051"));
        mvc.perform(get("/api/v1/analyses").param("status", "QUALIFIED").with(as("LAB_TECHNICIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void get_existing_returns200() throws Exception {
        mvc.perform(get("/api/v1/analyses/{id}", analysisId).with(as("LAB_TECHNICIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void get_unknown_returns404ProblemDetails() throws Exception {
        mvc.perform(get("/api/v1/analyses/{id}", 9999).with(as("LAB_TECHNICIAN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------- tri ----------

    @ParameterizedTest
    @ValueSource(strings = {"foo", "foo.bar", "version", "testResult", "results", "createdAt,foo"})
    void list_unknownSort_returns400OnSort(String sort) throws Exception {
        mvc.perform(get("/api/v1/analyses").param("sort", sort).with(as("LAB_TECHNICIAN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("sort"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
        mvc.perform(get("/api/v1/analyses").param("status", "PENDING").param("sort", sort).with(as("LAB_TECHNICIAN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }

    @Test
    void list_oneUnknownSortAmongSeveral_returns400() throws Exception {
        mvc.perform(get("/api/v1/analyses").param("sort", "bagCode,desc", "foo,asc").with(as("LAB_TECHNICIAN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "bagCode", "donationId", "donorId", "declaredBloodGroup", "confirmedBloodGroup",
            "status", "rejectionReason", "rejectionCategory", "collectedAt", "reviewRequested", "reviewReason",
            "createdAt", "decidedAt"})
    void list_allowedSort_returns200(String property) throws Exception {
        mvc.perform(get("/api/v1/analyses").param("sort", property + ",desc").with(as("LAB_TECHNICIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
        mvc.perform(get("/api/v1/analyses").param("status", "PENDING").param("sort", property).with(as("LAB_TECHNICIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void list_severalSorts_areApplied() throws Exception {
        saveCreatedAt("DL-2026-000060", Instant.parse("2026-12-01T00:00:00Z"));
        mvc.perform(get("/api/v1/analyses").param("sort", "status,asc", "bagCode,desc").with(as("LAB_TECHNICIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bagCode").value("DL-2026-000060"))
                .andExpect(jsonPath("$.content[1].bagCode").value("DL-2026-000051"));
    }

    @Test
    void list_withoutSort_isOrderedByCreatedAtAscending() throws Exception {
        // Enregistrées dans l'ordre inverse de leur date de création : l'ordre des id ne suffit pas.
        saveCreatedAt("DL-2026-000062", Instant.parse("2026-12-02T00:00:00Z"));
        saveCreatedAt("DL-2026-000061", Instant.parse("2026-12-01T00:00:00Z"));
        mvc.perform(get("/api/v1/analyses").with(as("LAB_TECHNICIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bagCode").value("DL-2026-000061"))
                .andExpect(jsonPath("$.content[1].bagCode").value("DL-2026-000062"))
                .andExpect(jsonPath("$.content[2].bagCode").value("DL-2026-000051"));
    }

    private void saveCreatedAt(String bagCode, Instant createdAt) {
        Analysis analysis = new Analysis(bagCode, 2L, 2L, BloodGroup.A_POS, Instant.parse("2026-11-30T09:10:00Z"));
        ReflectionTestUtils.setField(analysis, "createdAt", createdAt);
        repository.save(analysis);
    }

    // ---------- création ----------

    @Test
    void create_valid_returns201WithLocation() throws Exception {
        mvc.perform(post("/api/v1/analyses").with(as("LAB_TECHNICIAN")).contentType(APPLICATION_JSON)
                .content("{\"bagCode\":\"DL-2026-000052\",\"donationId\":2,\"donorId\":2,\"bloodGroup\":\"A_POS\",\"collectedAt\":\"2026-12-08T09:10:00Z\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void create_duplicateBag_returns409() throws Exception {
        mvc.perform(post("/api/v1/analyses").with(as("ADMIN")).contentType(APPLICATION_JSON)
                .content("{\"bagCode\":\"DL-2026-000051\",\"donationId\":2,\"donorId\":2,\"bloodGroup\":\"A_POS\",\"collectedAt\":\"2026-12-08T09:10:00Z\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BAG_ALREADY_ANALYSED"));
    }

    @Test
    void create_invalidBody_returns400() throws Exception {
        mvc.perform(post("/api/v1/analyses").with(as("LAB_TECHNICIAN")).contentType(APPLICATION_JSON)
                .content("{\"bagCode\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void create_withoutCollectedAt_returns400() throws Exception {
        mvc.perform(post("/api/v1/analyses").with(as("LAB_TECHNICIAN")).contentType(APPLICATION_JSON)
                .content("{\"bagCode\":\"DL-2026-000053\",\"donationId\":2,\"donorId\":2,\"bloodGroup\":\"A_POS\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("collectedAt"));
    }

    @Test
    void create_withFutureCollectedAtOrWrongBagCode_returns400() throws Exception {
        for (String body : new String[]{
                "{\"bagCode\":\"DL-2026-000053\",\"donationId\":2,\"donorId\":2,\"bloodGroup\":\"A_POS\",\"collectedAt\":\"2999-01-01T00:00:00Z\"}",
                "{\"bagCode\":\"BAG-2026-D88BE918\",\"donationId\":2,\"donorId\":2,\"bloodGroup\":\"A_POS\",\"collectedAt\":\"2026-12-08T09:10:00Z\"}"}) {
            mvc.perform(post("/api/v1/analyses").with(as("LAB_TECHNICIAN")).contentType(APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    // ---------- résultats ----------

    @Test
    void putResults_valid_returns200() throws Exception {
        mvc.perform(put("/api/v1/analyses/{id}/results", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content(RESULTS_OK))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.hemoglobin").value(14.2))
                .andExpect(jsonPath("$.confirmedBloodGroup").value("O_NEG"));
    }

    @Test
    void putResults_missingField_returns400() throws Exception {
        mvc.perform(put("/api/v1/analyses/{id}/results", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content("{\"hiv\":\"NEGATIVE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void putResults_unknownEnumValue_returns400() throws Exception {
        mvc.perform(put("/api/v1/analyses/{id}/results", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content(RESULTS_OK.replace("\"hiv\":\"NEGATIVE\"", "\"hiv\":\"MAYBE\"")))
                .andExpect(status().isBadRequest());
    }

    // ---------- décision ----------

    @Test
    void decision_withoutResults_returns409() throws Exception {
        mvc.perform(patch("/api/v1/analyses/{id}/decision", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content("{\"decision\":\"QUALIFIED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESULTS_MISSING"));
    }

    @Test
    void decision_rejectionWithoutReason_returns400() throws Exception {
        mvc.perform(patch("/api/v1/analyses/{id}/decision", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content("{\"decision\":\"REJECTED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fullFlow_results_decision_thenLocked() throws Exception {
        mvc.perform(put("/api/v1/analyses/{id}/results", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content(RESULTS_OK)).andExpect(status().isOk());

        mvc.perform(patch("/api/v1/analyses/{id}/decision", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content("{\"decision\":\"QUALIFIED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUALIFIED"));

        mvc.perform(put("/api/v1/analyses/{id}/results", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content(RESULTS_OK))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ANALYSIS_ALREADY_DECIDED"));

        mvc.perform(patch("/api/v1/analyses/{id}/decision", analysisId).with(as("LAB_TECHNICIAN"))
                .contentType(APPLICATION_JSON).content("{\"decision\":\"REJECTED\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ANALYSIS_ALREADY_DECIDED"));
    }
}
