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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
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

    static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject("user-" + role)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    static RequestPostProcessor hospital(long hospitalId) {
        return jwt().jwt(j -> j.subject("hospital-sub-" + hospitalId).claim("hospital_id", hospitalId))
                .authorities(new SimpleGrantedAuthority("ROLE_HOSPITAL"));
    }
}
