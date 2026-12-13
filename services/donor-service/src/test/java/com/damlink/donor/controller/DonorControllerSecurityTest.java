package com.damlink.donor.controller;

import com.damlink.donor.config.SecurityConfig;
import com.damlink.donor.dto.EligibilityResponse;
import com.damlink.donor.exception.ConflictException;
import com.damlink.donor.exception.ForbiddenOperationException;
import com.damlink.donor.security.CurrentUser;
import com.damlink.donor.service.DonorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DonorController.class)
@Import(SecurityConfig.class)
class DonorControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DonorService donorService;

    @MockitoBean
    private CurrentUser currentUser;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static final String VALID_DONOR = """
            {"fullName":"Amine Ben Salah","email":"amine@example.tn","cin":"12345678",
             "bloodGroup":"O_NEG","city":"Tunis"}
            """;

    // Sans jeton : 401
    @Test
    void list_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/donors"))
                .andExpect(status().isUnauthorized());
    }

    // Mauvais rôle : 403
    @Test
    void list_asDonor_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/donors").with(as("DONOR")))
                .andExpect(status().isForbidden());
    }

    // Bon rôle : 200
    @Test
    void list_asCollectionAgent_returns200() throws Exception {
        when(donorService.search(any(), any(), any())).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/donors").with(as("COLLECTION_AGENT")))
                .andExpect(status().isOk());
    }

    // Seul un DONOR peut s'inscrire
    @Test
    void create_asCollectionAgent_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/donors")
                        .with(as("COLLECTION_AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_DONOR))
                .andExpect(status().isForbidden());
    }

    // Validation : 400 avec un code stable
    @Test
    void create_asDonor_withInvalidBody_returns400WithCode() throws Exception {
        String invalid = """
                {"fullName":"","email":"abc","cin":"1","bloodGroup":"O_NEG","city":"Tunis"}
                """;

        mockMvc.perform(post("/api/v1/donors")
                        .with(as("DONOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // Seul COLLECTION_AGENT peut ajourner un donneur
    @Test
    void addDeferral_asDonor_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/donors/1/deferrals")
                        .with(as("DONOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Fièvre\",\"endDate\":\"2027-01-30\",\"permanent\":false}"))
                .andExpect(status().isForbidden());
    }

    // Propriété des données : le donneur d'un autre => 403 avec code stable
    @Test
    void eligibility_ofAnotherDonor_returns403WithCode() throws Exception {
        when(donorService.eligibility(1L))
                .thenThrow(new ForbiddenOperationException("DONOR_NOT_OWNED", "Ce donneur n'est pas le vôtre"));

        mockMvc.perform(get("/api/v1/donors/1/eligibility").with(as("DONOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DONOR_NOT_OWNED"));
    }

    // --- Lot B1 : GET /api/v1/donors/me/eligibility ---

    private static RequestPostProcessor donorToken() {
        return jwt().jwt(j -> j.subject("3f1c2b9e-7a4d-4e8b-9c1a-2b3c4d5e6f70")
                        .claim("preferred_username", "donor1"))
                .authorities(new SimpleGrantedAuthority("ROLE_DONOR"));
    }

    @Test
    void myEligibility_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/donors/me/eligibility"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void myEligibility_asCollectionAgent_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/donors/me/eligibility").with(as("COLLECTION_AGENT")))
                .andExpect(status().isForbidden());
    }

    // Le littéral /me/eligibility n'est pas capturé par /{id}/eligibility
    @Test
    void myEligibility_asDonor_returns200WithBody() throws Exception {
        when(donorService.myEligibility()).thenReturn(new EligibilityResponse(1L, true, "OK", null));

        mockMvc.perform(get("/api/v1/donors/me/eligibility").with(donorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.donorId").value(1))
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.reason").value("OK"))
                .andExpect(jsonPath("$.nextEligibleDate").doesNotExist());
        verify(donorService, never()).eligibility(any());
    }

    // Realm recréé : sub différent => 409 Problem Details, jamais 500
    @Test
    void me_withDifferentSub_returns409WithCode() throws Exception {
        when(donorService.getMe()).thenThrow(new ConflictException("DONOR_IDENTITY_MISMATCH",
                "Ce profil donneur est rattaché à un autre compte Keycloak"));

        mockMvc.perform(get("/api/v1/donors/me").with(donorToken()))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DONOR_IDENTITY_MISMATCH"));
    }

    @Test
    void myEligibility_withDifferentSub_returns409WithCode() throws Exception {
        when(donorService.myEligibility()).thenThrow(new ConflictException("DONOR_IDENTITY_MISMATCH",
                "Ce profil donneur est rattaché à un autre compte Keycloak"));

        mockMvc.perform(get("/api/v1/donors/me/eligibility").with(donorToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DONOR_IDENTITY_MISMATCH"));
    }
}