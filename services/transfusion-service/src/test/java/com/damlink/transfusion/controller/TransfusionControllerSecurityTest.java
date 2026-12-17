package com.damlink.transfusion.controller;

import com.damlink.transfusion.entity.Patient;
import com.damlink.transfusion.entity.Transfusion;
import com.damlink.transfusion.enums.BloodGroup;
import com.damlink.transfusion.feign.StockClient;
import com.damlink.transfusion.feign.StockUnitResponse;
import com.damlink.transfusion.repository.PatientRepository;
import com.damlink.transfusion.repository.TransfusionRepository;
import com.damlink.transfusion.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.UUID;

import static com.damlink.transfusion.support.TestJwts.as;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sécurité de TransfusionController : 401 sans jeton, 403 mauvais rôle, 403 FORBIDDEN sur un patient
 * ou une transfusion d'un autre hôpital, 2xx avec le bon rôle. StockClient est simulé (contexte et
 * base dédiés, car le mock change la composition du contexte).
 */
@ServiceIntegrationTest
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:transfusion-security-it;MODE=MySQL;DB_CLOSE_DELAY=-1")
class TransfusionControllerSecurityTest {

    private static final long OWN_HOSPITAL = 1L;
    private static final long OTHER_HOSPITAL = 2L;
    private static final String TRACE = "/api/v1/transfusions/units/{code}/trace";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private TransfusionRepository transfusionRepository;

    @MockitoBean
    private StockClient stockClient;

    private Patient ownPatient;
    private Long otherHospitalPatientId;
    private Transfusion ownTransfusion;
    private Transfusion otherHospitalTransfusion;

    @BeforeEach
    void setUp() {
        ownPatient = patientRepository.save(patient(OWN_HOSPITAL));
        Patient otherPatient = patientRepository.save(patient(OTHER_HOSPITAL));
        otherHospitalPatientId = otherPatient.getId();
        ownTransfusion = transfusionRepository.save(transfusion(ownPatient, OWN_HOSPITAL));
        otherHospitalTransfusion = transfusionRepository.save(transfusion(otherPatient, OTHER_HOSPITAL));
    }

    private static Patient patient(long hospitalId) {
        return Patient.builder().anonymousCode("PAT-SEC-" + UUID.randomUUID())
                .bloodGroup(BloodGroup.A_POS).birthYear(1985).hospitalId(hospitalId).build();
    }

    private static Transfusion transfusion(Patient patient, long hospitalId) {
        return Transfusion.builder().patient(patient).unitCode("DL-SEC-" + UUID.randomUUID())
                .hospitalId(hospitalId).nurseName("Amira Ben Ali").build();
    }

    private static String transfusionJson(Long patientId, String unitCode) {
        return """
                { "patientId": %d, "unitCode": "%s", "nurseName": "Amira Ben Ali", "notes": "RAS" }
                """.formatted(patientId, unitCode);
    }

    private static final String REACTION_JSON = """
            { "reactionType": "FEBRILE", "severity": "MODERATE", "description": "Fièvre 38.5°C" }
            """;

    // ---- POST /api/v1/transfusions (HOSPITAL) ----

    @Test
    void recordWithoutTokenReturns401() throws Exception {
        mockMvc.perform(post("/api/v1/transfusions").contentType(MediaType.APPLICATION_JSON)
                        .content(transfusionJson(ownPatient.getId(), "DL-2026-000001")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void recordWithWrongRoleReturns403NotServerError() throws Exception {
        mockMvc.perform(post("/api/v1/transfusions").with(as("DONOR", "donor1", null))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transfusionJson(ownPatient.getId(), "DL-2026-000001")))
                .andExpect(status().isForbidden());
        verify(stockClient, never()).getUnitByCode(anyString());
    }

    @Test
    void recordForPatientOfOtherHospitalGetsForbiddenCode() throws Exception {
        mockMvc.perform(post("/api/v1/transfusions").with(as("HOSPITAL", "hospital1", OWN_HOSPITAL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transfusionJson(otherHospitalPatientId, "DL-2026-000002")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        // Contrôle de propriété avant tout appel distant.
        verify(stockClient, never()).getUnitByCode(anyString());
    }

    @Test
    void hospitalRecordsTransfusionForOwnPatient() throws Exception {
        String code = "DL-SEC-" + UUID.randomUUID();
        when(stockClient.getUnitByCode(code)).thenReturn(new StockUnitResponse(code, BloodGroup.O_NEG, "RED_CELLS",
                "DELIVERED", LocalDate.now().plusDays(10), false, OWN_HOSPITAL));
        mockMvc.perform(post("/api/v1/transfusions").with(as("HOSPITAL", "hospital1", OWN_HOSPITAL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transfusionJson(ownPatient.getId(), code)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.unitCode").value(code))
                .andExpect(jsonPath("$.hospitalId").value(OWN_HOSPITAL));
    }

    // ---- POST /api/v1/transfusions/{id}/reactions (HOSPITAL propriétaire) ----

    @Test
    void reactionWithoutTokenReturns401() throws Exception {
        mockMvc.perform(post("/api/v1/transfusions/{id}/reactions", ownTransfusion.getId())
                        .contentType(MediaType.APPLICATION_JSON).content(REACTION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void reactionWithWrongRoleReturns403NotServerError() throws Exception {
        mockMvc.perform(post("/api/v1/transfusions/{id}/reactions", ownTransfusion.getId())
                        .with(as("QUALITY_AGENT", "quality1", null))
                        .contentType(MediaType.APPLICATION_JSON).content(REACTION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    void reactionOnTransfusionOfOtherHospitalGetsForbiddenCode() throws Exception {
        mockMvc.perform(post("/api/v1/transfusions/{id}/reactions", otherHospitalTransfusion.getId())
                        .with(as("HOSPITAL", "hospital1", OWN_HOSPITAL))
                        .contentType(MediaType.APPLICATION_JSON).content(REACTION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void hospitalReportsReactionOnOwnTransfusion() throws Exception {
        mockMvc.perform(post("/api/v1/transfusions/{id}/reactions", ownTransfusion.getId())
                        .with(as("HOSPITAL", "hospital1", OWN_HOSPITAL))
                        .contentType(MediaType.APPLICATION_JSON).content(REACTION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transfusionId").value(ownTransfusion.getId()));
    }

    // ---- GET /api/v1/transfusions/units/{code}/trace (ADMIN, QUALITY_AGENT) ----

    @Test
    void traceWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get(TRACE, ownTransfusion.getUnitCode())).andExpect(status().isUnauthorized());
    }

    @Test
    void traceWithWrongRoleReturns403NotServerError() throws Exception {
        for (String role : new String[]{"DONOR", "HOSPITAL"}) {
            mockMvc.perform(get(TRACE, ownTransfusion.getUnitCode()).with(as(role, "user-" + role, OWN_HOSPITAL)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void adminAndQualityAgentReadTrace() throws Exception {
        for (String role : new String[]{"ADMIN", "QUALITY_AGENT"}) {
            mockMvc.perform(get(TRACE, ownTransfusion.getUnitCode()).with(as(role, "user-" + role, null)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.unitCode").value(ownTransfusion.getUnitCode()));
        }
    }
}
