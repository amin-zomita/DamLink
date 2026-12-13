package com.damlink.transfusion.controller;

import com.damlink.transfusion.config.DataInitializer;
import com.damlink.transfusion.entity.Hospital;
import com.damlink.transfusion.repository.HospitalRepository;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/hospitals/{id} : rôles, contrôle de propriété HOSPITAL et données de démo 1 / 2. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:transfusion-hospital-it;MODE=MySQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HospitalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HospitalRepository hospitalRepository;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() throws Exception {
        // DataInitializer est exclu du profil test : on l'exécute à la main sur la base vide.
        if (hospitalRepository.count() == 0) {
            new DataInitializer(hospitalRepository).run(null);
        }
        when(jwtDecoder.decode("hospital1-token")).thenReturn(TestJwts.jwt("hospital1-token", "hospital1", "HOSPITAL", 1L));
        when(jwtDecoder.decode("stock-token")).thenReturn(TestJwts.jwt("stock-token", "stock1", "STOCK_MANAGER", null));
        when(jwtDecoder.decode("donor-token")).thenReturn(TestJwts.jwt("donor-token", "donor1", "DONOR", null));
        when(jwtDecoder.decode("admin-token")).thenReturn(TestJwts.jwt("admin-token", "admin", "ADMIN", null));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void demoHospitalsHaveIds1And2AndAreActive() {
        List<Hospital> all = hospitalRepository.findAll();
        assertThat(all).extracting(Hospital::getId).containsExactlyInAnyOrder(1L, 2L);
        assertThat(all).allMatch(Hospital::isActive);
    }

    @Test
    void withoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/1")).andExpect(status().isUnauthorized());
    }

    @Test
    void hospitalReadsOwnHospital() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/1").header(HttpHeaders.AUTHORIZATION, bearer("hospital1-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("CHU démo Tunis"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void hospitalCannotReadOtherHospital() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/2").header(HttpHeaders.AUTHORIZATION, bearer("hospital1-token")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void hospitalGetsForbiddenEvenForUnknownId() throws Exception {
        // Contrôle de propriété avant la recherche : on ne révèle pas l'existence.
        mockMvc.perform(get("/api/v1/hospitals/999").header(HttpHeaders.AUTHORIZATION, bearer("hospital1-token")))
                .andExpect(status().isForbidden());
    }

    @Test
    void stockManagerReadsAnyHospital() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/2").header(HttpHeaders.AUTHORIZATION, bearer("stock-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Hôpital démo Sfax"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void donorIsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/1").header(HttpHeaders.AUTHORIZATION, bearer("donor-token")))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownHospitalReturns404ForAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/hospitals/999").header(HttpHeaders.AUTHORIZATION, bearer("admin-token")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HOSPITAL_NOT_FOUND"));
    }
}
