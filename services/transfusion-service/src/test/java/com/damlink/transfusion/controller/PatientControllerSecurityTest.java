package com.damlink.transfusion.controller;

import com.damlink.transfusion.entity.Patient;
import com.damlink.transfusion.enums.BloodGroup;
import com.damlink.transfusion.repository.PatientRepository;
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
 * Sécurité de PatientController : 401 sans jeton, 403 mauvais rôle, 403 FORBIDDEN sur le dossier
 * d'un patient d'un autre hôpital, 2xx pour l'hôpital propriétaire.
 */
@ServiceIntegrationTest
class PatientControllerSecurityTest {

    private static final long OWN_HOSPITAL = 1L;
    private static final long OTHER_HOSPITAL = 2L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PatientRepository patientRepository;

    private Long patientId;

    @BeforeEach
    void setUp() {
        patientId = patientRepository.save(Patient.builder()
                .anonymousCode("PAT-SEC-" + UUID.randomUUID())
                .bloodGroup(BloodGroup.A_POS).birthYear(1985).hospitalId(OWN_HOSPITAL)
                .build()).getId();
    }

    private static String patientJson() {
        return """
                { "anonymousCode": "PAT-%s", "bloodGroup": "A_POS", "birthYear": 1985 }
                """.formatted(UUID.randomUUID());
    }

    // ---- POST /api/v1/patients (HOSPITAL) ----

    @Test
    void createWithoutTokenReturns401() throws Exception {
        mockMvc.perform(post("/api/v1/patients").contentType(MediaType.APPLICATION_JSON).content(patientJson()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createWithWrongRoleReturns403NotServerError() throws Exception {
        mockMvc.perform(post("/api/v1/patients").with(as("DONOR", "donor1", null))
                        .contentType(MediaType.APPLICATION_JSON).content(patientJson()))
                .andExpect(status().isForbidden());
    }

    @Test
    void hospitalCreatesPatientInItsOwnHospital() throws Exception {
        mockMvc.perform(post("/api/v1/patients").with(as("HOSPITAL", "hospital1", OWN_HOSPITAL))
                        .contentType(MediaType.APPLICATION_JSON).content(patientJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hospitalId").value(OWN_HOSPITAL));
    }

    // ---- GET /api/v1/patients/{id}/transfusions (HOSPITAL propriétaire) ----

    @Test
    void transfusionsWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/patients/{id}/transfusions", patientId)).andExpect(status().isUnauthorized());
    }

    @Test
    void transfusionsWithWrongRoleReturns403NotServerError() throws Exception {
        mockMvc.perform(get("/api/v1/patients/{id}/transfusions", patientId).with(as("ADMIN", "admin", null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/patients/{id}/transfusions", patientId).with(as("DONOR", "donor1", null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void otherHospitalGetsForbiddenCode() throws Exception {
        mockMvc.perform(get("/api/v1/patients/{id}/transfusions", patientId)
                        .with(as("HOSPITAL", "hospital2", OTHER_HOSPITAL)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void ownerReadsTransfusions() throws Exception {
        mockMvc.perform(get("/api/v1/patients/{id}/transfusions", patientId)
                        .with(as("HOSPITAL", "hospital1", OWN_HOSPITAL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }
}
