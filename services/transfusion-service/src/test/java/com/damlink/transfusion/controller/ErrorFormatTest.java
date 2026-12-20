package com.damlink.transfusion.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.damlink.transfusion.support.ServiceIntegrationTest;
import com.damlink.transfusion.support.TestJwts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

/** Codes d'erreur stables du contrat MS5 §1.5. */
@ServiceIntegrationTest
class ErrorFormatTest {

    private static final String PATIENTS = "/api/v1/patients";

    @Autowired
    private MockMvc mvc;

    @Test
    void invalidBody_returnsValidationErrorWithFields() throws Exception {
        mvc.perform(post(PATIENTS).with(TestJwts.as("HOSPITAL", "hospital1", 1L))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[*].field", hasItem("anonymousCode")));
    }

    @Test
    void malformedJson_returnsMalformedJson() throws Exception {
        mvc.perform(post(PATIENTS).with(TestJwts.as("HOSPITAL", "hospital1", 1L))
                        .contentType(MediaType.APPLICATION_JSON).content("{ invalide"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void nonNumericId_returnsValidationErrorWithField() throws Exception {
        mvc.perform(get(PATIENTS + "/abc/transfusions").with(TestJwts.as("HOSPITAL", "hospital1", 1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("id"));
    }

    /** Même code que stock-service, claim absent ou inexploitable. */
    @Test
    void missingOrInvalidHospitalClaim_returnsHospitalClaimMissing() throws Exception {
        mvc.perform(get(PATIENTS + "/1/transfusions").with(TestJwts.as("HOSPITAL", "hospital1", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_MISSING"));
        mvc.perform(get(PATIENTS + "/1/transfusions").with(SecurityMockMvcRequestPostProcessors.jwt()
                        .jwt(j -> j.claim("hospital_id", "abc"))
                        .authorities(new SimpleGrantedAuthority("ROLE_HOSPITAL"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_MISSING"));
    }

    /** Refus de rôle : 403 sans corps de Spring Security, norme commune des services. */
    @Test
    void wrongRole_returns403WithoutBody() throws Exception {
        mvc.perform(get(PATIENTS + "/1/transfusions").with(TestJwts.as("DONOR", "donor1", null)))
                .andExpect(status().isForbidden())
                .andExpect(content().string(""));
    }
}
