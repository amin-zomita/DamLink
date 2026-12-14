package com.damlink.transfusion.controller;

import com.damlink.transfusion.config.DataInitializer;
import com.damlink.transfusion.entity.Patient;
import com.damlink.transfusion.entity.Transfusion;
import com.damlink.transfusion.enums.BloodGroup;
import com.damlink.transfusion.repository.HospitalRepository;
import com.damlink.transfusion.repository.PatientRepository;
import com.damlink.transfusion.repository.TransfusionRepository;
import com.damlink.transfusion.support.TestJwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/transfusions/units/{code}/trace : chemin routable par la Gateway (lot B3) et rôles. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:transfusion-trace-it;MODE=MySQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UnitTraceControllerTest {

    private static final String UNIT = "DL-2026-900003";
    private static final String TRACE = "/api/v1/transfusions/units/{code}/trace";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HospitalRepository hospitalRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private TransfusionRepository transfusionRepository;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() throws Exception {
        if (hospitalRepository.count() == 0) {
            new DataInitializer(hospitalRepository).run(null);
            Patient patient = patientRepository.save(Patient.builder()
                    .anonymousCode("PAT-TRACE-1").bloodGroup(BloodGroup.A_POS).birthYear(1985).hospitalId(1L).build());
            transfusionRepository.save(Transfusion.builder()
                    .patient(patient).unitCode(UNIT).hospitalId(1L).nurseName("Amira Ben Ali")
                    .transfusedAt(Instant.parse("2026-12-13T10:00:00Z")).build());
        }
        when(jwtDecoder.decode("admin-token")).thenReturn(TestJwts.jwt("admin-token", "admin1", "ADMIN", null));
        when(jwtDecoder.decode("quality-token")).thenReturn(TestJwts.jwt("quality-token", "quality1", "QUALITY_AGENT", null));
        when(jwtDecoder.decode("hospital1-token")).thenReturn(TestJwts.jwt("hospital1-token", "hospital1", "HOSPITAL", 1L));
    }

    @Test
    void adminAndQualityAgentReadTrace() throws Exception {
        for (String token : new String[]{"admin-token", "quality-token"}) {
            mockMvc.perform(get(TRACE, UNIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.unitCode").value(UNIT))
                    .andExpect(jsonPath("$.patientAnonymousCode").value("PAT-TRACE-1"))
                    .andExpect(jsonPath("$.hospital.id").value(1));
        }
    }

    @Test
    void unknownUnitReturns404WithCode() throws Exception {
        mockMvc.perform(get(TRACE, "DL-2026-999999").header(HttpHeaders.AUTHORIZATION, "Bearer admin-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("UNIT_TRACE_NOT_FOUND"));
    }

    @Test
    void withoutTokenReturns401AndWrongRole403() throws Exception {
        mockMvc.perform(get(TRACE, UNIT)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(TRACE, UNIT).header(HttpHeaders.AUTHORIZATION, "Bearer hospital1-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void oldPathUnderUnitsIsGone() throws Exception {
        mockMvc.perform(get("/api/v1/units/{code}/trace", UNIT).header(HttpHeaders.AUTHORIZATION, "Bearer admin-token"))
                .andExpect(status().isNotFound());
    }
}
