package com.damlink.stock.controller;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.support.DbFixture;
import com.damlink.stock.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;


import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static com.damlink.stock.support.TestJwt.as;
import static com.damlink.stock.support.TestJwt.hospital;
import static com.damlink.stock.support.TestJwt.hospitalAsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /api/v1/units : codes HTTP, rôles, Problem Details, pagination (H2, jetons jwt()). */
@ServiceIntegrationTest
class UnitControllerTest {

    private static final String UNITS = "/api/v1/units";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private BloodUnitRepository unitRepository;

    private DbFixture db;
    private StorageCenter center;
    private BloodUnit later;
    private BloodUnit sooner;

    @BeforeEach
    void setUp() {
        db = new DbFixture(context);
        db.clear();
        center = db.center("CNTS-TUNIS", true);
        later = db.available(center, BloodGroup.O_NEG, 30);
        sooner = db.available(center, BloodGroup.O_NEG, 5);
        db.unit(center, BloodGroup.O_NEG, ProductType.RED_CELLS, UnitStatus.QUARANTINED, 10);
        db.available(center, BloodGroup.A_POS, 10);
    }

    @Test
    void search_withoutToken_returns401() throws Exception {
        mvc.perform(get(UNITS)).andExpect(status().isUnauthorized());
    }

    @Test
    void search_asHospital_returns403() throws Exception {
        mvc.perform(get(UNITS).with(hospital(1))).andExpect(status().isForbidden());
    }

    @Test
    void search_asStockManager_returnsFilteredPageSortedFefo() throws Exception {
        mvc.perform(get(UNITS).param("bloodGroup", "O_NEG").param("status", "AVAILABLE").with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].code").value(sooner.getCode()))
                .andExpect(jsonPath("$.content[1].code").value(later.getCode()))
                .andExpect(jsonPath("$.content[0].expired").value(false))
                .andExpect(jsonPath("$.content[0].centerCode").value("CNTS-TUNIS"))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0));
    }

    @Test
    void search_withUnknownEnumValue_returns400ValidationError() throws Exception {
        mvc.perform(get(UNITS).param("status", "INCONNU").with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("status"));
    }

    /** Liste blanche des tris (contrat §4) : toute autre propriété, même portée par l'entité, donne 400 et jamais 500. */
    @ParameterizedTest
    @ValueSource(strings = {"foo", "foo.bar", "version", "createdAt", "center.id", "c.id", "centerId", "expired",
            "id,asc,ignorecase"})
    void search_withUnsupportedSort_returns400OnSort(String sort) throws Exception {
        mvc.perform(get(UNITS).param("sort", sort).with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value("sort"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    @Test
    void search_withOneUnsupportedSortAmongSeveral_returns400OnSort() throws Exception {
        mvc.perform(get(UNITS).param("sort", "status,asc", "foo,desc").with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "code", "donationId", "bloodGroup", "productType", "collectedAt", "qualifiedAt",
            "expiryDate", "status", "deliveredToHospitalId", "updatedAt"})
    void search_withSupportedSort_returns200(String property) throws Exception {
        mvc.perform(get(UNITS).param("sort", property + ",desc").with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(4)));
    }

    @Test
    void search_withSeveralSorts_appliesThemInOrder() throws Exception {
        mvc.perform(get(UNITS).param("sort", "bloodGroup,asc", "expiryDate,desc").param("status", "AVAILABLE")
                        .with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bloodGroup").value("A_POS"))
                .andExpect(jsonPath("$.content[1].code").value(later.getCode()))
                .andExpect(jsonPath("$.content[2].code").value(sooner.getCode()));
    }

    @Test
    void getByCode_unknown_returns404ProblemDetails() throws Exception {
        mvc.perform(get(UNITS + "/INCONNU").with(as("STOCK_MANAGER")))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.instance").value(UNITS + "/INCONNU"));
    }

    @Test
    void getByCode_hospital_onlyForUnitDeliveredToIt() throws Exception {
        sooner.setStatus(UnitStatus.DELIVERED);
        sooner.setDeliveredToHospitalId(1L);
        unitRepository.save(sooner);

        mvc.perform(get(UNITS + "/" + sooner.getCode()).with(hospital(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveredToHospitalId").value(1));
        mvc.perform(get(UNITS + "/" + sooner.getCode()).with(hospital(2)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(UNITS + "/" + sooner.getCode()).with(as("HOSPITAL")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_MISSING"));
    }

    @Test
    void summary_returnsEightLinesForCenter_and404ForUnknownCenter() throws Exception {
        mvc.perform(get(UNITS + "/summary").param("centerId", center.getId().toString()).with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[?(@.bloodGroup == 'O_NEG')].available").value(2))
                .andExpect(jsonPath("$[?(@.bloodGroup == 'O_NEG')].critical").value(true));
        mvc.perform(get(UNITS + "/summary").param("centerId", "999999").with(as("STOCK_MANAGER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void quarantine_thenMovements_historyIsRecorded() throws Exception {
        mvc.perform(patch(UNITS + "/" + sooner.getCode() + "/status").with(as("STOCK_MANAGER"))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"QUARANTINED\",\"reason\":\"Hemolyse\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUARANTINED"));
        mvc.perform(get(UNITS + "/" + sooner.getCode() + "/movements").with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("QUARANTINE"))
                .andExpect(jsonPath("$[0].fromStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$[0].reason").value("Hemolyse"));
    }

    @Test
    void changeStatus_withoutReason_returns400WithField() throws Exception {
        mvc.perform(patch(UNITS + "/" + sooner.getCode() + "/status").with(as("STOCK_MANAGER"))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"QUARANTINED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("reason"));
    }

    @Test
    void changeStatus_toNonManualTarget_returns409InvalidTransition() throws Exception {
        mvc.perform(patch(UNITS + "/" + sooner.getCode() + "/status").with(as("STOCK_MANAGER"))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"DELIVERED\",\"reason\":\"test\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    void changeStatus_asHospital_returns403() throws Exception {
        mvc.perform(patch(UNITS + "/" + sooner.getCode() + "/status").with(hospital(1))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"QUARANTINED\",\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    // --- Matrice de sécurité (contrat §4) : 401 sans jeton, 403 DONOR / HOSPITAL, 200 STOCK_MANAGER ---

    /** Endpoint testé : méthode, URI, corps éventuel. */
    private record Endpoint(String method, String uri, String body) {

        MockHttpServletRequestBuilder request() {
            MockHttpServletRequestBuilder builder = "PATCH".equals(method) ? patch(uri) : get(uri);
            return body == null ? builder : builder.contentType(APPLICATION_JSON).content(body);
        }
    }

    /** Endpoints réservés à STOCK_MANAGER (le PATCH en dernier : il modifie l'unité). */
    private List<Endpoint> managerOnlyEndpoints() {
        String code = sooner.getCode();
        return List.of(
                new Endpoint("GET", UNITS, null),
                new Endpoint("GET", UNITS + "/summary", null),
                new Endpoint("GET", UNITS + "/" + code + "/movements", null),
                new Endpoint("PATCH", UNITS + "/" + code + "/status", "{\"status\":\"QUARANTINED\",\"reason\":\"Controle\"}"));
    }

    @Test
    void managerOnlyEndpoints_securityMatrix() throws Exception {
        for (Endpoint e : managerOnlyEndpoints()) {
            mvc.perform(e.request()).andExpect(status().isUnauthorized());
            mvc.perform(e.request().with(as("DONOR"))).andExpect(status().isForbidden());
            mvc.perform(e.request().with(as("QUALITY_AGENT"))).andExpect(status().isForbidden());
            mvc.perform(e.request().with(hospital(1))).andExpect(status().isForbidden());
            mvc.perform(e.request().with(as("STOCK_MANAGER"))).andExpect(status().isOk());
        }
    }

    @Test
    void getByCode_securityMatrix_401_403Donor_200Manager() throws Exception {
        String uri = UNITS + "/" + later.getCode();
        mvc.perform(get(uri)).andExpect(status().isUnauthorized());
        mvc.perform(get(uri).with(as("DONOR"))).andExpect(status().isForbidden());
        mvc.perform(get(uri).with(as("STOCK_MANAGER"))).andExpect(status().isOk());
    }

    @Test
    void getByCode_demoUnit900003_hospital1Allowed_hospital2Forbidden_numberAndStringClaims() throws Exception {
        db.deliveredWithCode(center, "DL-2026-900003", 1);
        String uri = UNITS + "/DL-2026-900003";

        mvc.perform(get(uri).with(hospital(1))).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("DL-2026-900003"))
                .andExpect(jsonPath("$.status").value("DELIVERED"));
        mvc.perform(get(uri).with(hospitalAsString("1"))).andExpect(status().isOk());
        mvc.perform(get(uri).with(hospital(2))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(uri).with(hospitalAsString("2"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void getByCode_hospitalWithUnreadableClaim_returns403ClaimMissing_not500() throws Exception {
        db.deliveredWithCode(center, "DL-2026-900003", 1);
        mvc.perform(get(UNITS + "/DL-2026-900003").with(hospitalAsString("abc")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_MISSING"));
    }
}
