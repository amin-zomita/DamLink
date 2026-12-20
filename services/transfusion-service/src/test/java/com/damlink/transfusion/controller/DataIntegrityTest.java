package com.damlink.transfusion.controller;

import com.damlink.transfusion.repository.HospitalRepository;
import com.damlink.transfusion.support.ServiceIntegrationTest;
import com.damlink.transfusion.support.TestJwts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contraintes de la base : jamais 500 pour un doublon concurrent ou une valeur trop longue (guide §9). */
@ServiceIntegrationTest
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:transfusion-integrity-it;MODE=MySQL;DB_CLOSE_DELAY=-1")
class DataIntegrityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoSpyBean
    private HospitalRepository hospitalRepository;

    @Test
    void concurrentDuplicateReturns409() throws Exception {
        // Les deux requêtes passent le contrôle du service : seule la contrainte unique arrête la seconde.
        doReturn(false).when(hospitalRepository).existsByNameIgnoreCase(anyString());
        createHospital("Hôpital concurrent").andExpect(status().isCreated());
        createHospital("Hôpital concurrent")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UNIQUE_CONSTRAINT_VIOLATION"));
    }

    @Test
    void tooLongValueReturns400() throws Exception {
        createHospital("x".repeat(300))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("corps"));
    }

    private ResultActions createHospital(String name) throws Exception {
        return mockMvc.perform(post("/api/v1/hospitals")
                .with(TestJwts.as("ADMIN", "admin1", null))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"city\":\"Tunis\",\"address\":\"1 rue Test\",\"phone\":\"70000000\"}"));
    }
}
