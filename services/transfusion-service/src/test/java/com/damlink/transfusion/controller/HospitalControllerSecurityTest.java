package com.damlink.transfusion.controller;

import com.damlink.transfusion.entity.Hospital;
import com.damlink.transfusion.repository.HospitalRepository;
import com.damlink.transfusion.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static com.damlink.transfusion.support.TestJwts.as;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sécurité de HospitalController (guide §13.1) : 401 sans jeton, 403 mauvais rôle (refus de
 * Spring Security, jamais 500), 403 FORBIDDEN hors de son hôpital, 2xx avec le bon rôle.
 */
@ServiceIntegrationTest
class HospitalControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HospitalRepository hospitalRepository;

    private Long ownHospitalId;

    @BeforeEach
    void setUp() {
        ownHospitalId = hospitalRepository.save(Hospital.builder()
                .name("Hôpital sécurité " + UUID.randomUUID())
                .city("Tunis").address("Rue test").phone("+21670000000").active(true)
                .build()).getId();
    }

    private static String hospitalJson() {
        return """
                { "name": "Hôpital %s", "city": "Sousse", "address": "Rue 1", "phone": "+21673000000" }
                """.formatted(UUID.randomUUID());
    }

    // ---- POST /api/v1/hospitals (ADMIN) ----

    @Test
    void createWithoutTokenReturns401() throws Exception {
        mockMvc.perform(post("/api/v1/hospitals").contentType(MediaType.APPLICATION_JSON).content(hospitalJson()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createWithWrongRoleReturns403NotServerError() throws Exception {
        for (String role : new String[]{"DONOR", "HOSPITAL"}) {
            mockMvc.perform(post("/api/v1/hospitals").with(as(role, "user-" + role, 1L))
                            .contentType(MediaType.APPLICATION_JSON).content(hospitalJson()))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void adminCreatesHospital() throws Exception {
        mockMvc.perform(post("/api/v1/hospitals").with(as("ADMIN", "admin", null))
                        .contentType(MediaType.APPLICATION_JSON).content(hospitalJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber());
    }

    // ---- GET /api/v1/hospitals/{id} (HOSPITAL propriétaire, STOCK_MANAGER, ADMIN) ----

    @Test
    void getWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/{id}", ownHospitalId)).andExpect(status().isUnauthorized());
    }

    @Test
    void getWithWrongRoleReturns403NotServerError() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/{id}", ownHospitalId).with(as("DONOR", "donor1", null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void hospitalReadingOtherHospitalGetsForbiddenCode() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/{id}", ownHospitalId)
                        .with(as("HOSPITAL", "hospital-other", ownHospitalId + 1000)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void ownerStockManagerAndAdminReadHospital() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/{id}", ownHospitalId).with(as("HOSPITAL", "hospital-own", ownHospitalId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ownHospitalId));
        mockMvc.perform(get("/api/v1/hospitals/{id}", ownHospitalId).with(as("STOCK_MANAGER", "stock1", null)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/hospitals/{id}", ownHospitalId).with(as("ADMIN", "admin", null)))
                .andExpect(status().isOk());
    }
}
