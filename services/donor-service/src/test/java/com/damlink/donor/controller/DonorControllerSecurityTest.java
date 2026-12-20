package com.damlink.donor.controller;

import com.damlink.donor.domain.Donor;
import com.damlink.donor.domain.DonorStatus;
import com.damlink.donor.support.DonorTestSupport;
import com.damlink.donor.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sécurité de DonorController (guide §13.1) : 401 sans jeton, 403 avec un mauvais rôle,
 * 403 DONOR_NOT_OWNED sur le donneur d'un autre, 2xx avec le bon rôle.
 * Contexte complet (@ServiceIntegrationTest) : vrais DonorService et CurrentUser, base H2 en mémoire,
 * le contrôle de propriété est donc réellement exercé.
 */
@ServiceIntegrationTest
class DonorControllerSecurityTest extends DonorTestSupport {

    private static final String OTHER_SUB = "9a8b7c6d-5e4f-4a3b-2c1d-0e9f8a7b6c5d";

    @Autowired
    private MockMvc mockMvc;

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    // Jeton DONOR avec sub et preferred_username (identification du donneur courant, contrat §2.1)
    private static RequestPostProcessor donorToken(String sub, String username) {
        return jwt().jwt(j -> j.subject(sub).claim("preferred_username", username))
                .authorities(new SimpleGrantedAuthority("ROLE_DONOR"));
    }

    private static RequestPostProcessor donorToken() {
        return donorToken(SUB, "donor1");
    }

    private static final String VALID_DONOR = """
            {"fullName":"Amine Ben Salah","email":"amine@example.tn","cin":"12345678",
             "bloodGroup":"O_NEG","city":"Tunis"}
            """;

    private static String deferral() {
        return "{\"reason\":\"Fièvre\",\"endDate\":\"%s\",\"permanent\":false}"
                .formatted(LocalDate.now().plusDays(30));
    }

    // Donneur "donor1" (celui du jeton donorToken()) et donneur "donor2" appartenant à un autre compte
    private Donor saveOwnDonor() {
        return donorRepository.save(newDonor("donor1"));
    }

    private Donor saveOtherDonor() {
        Donor other = newDonor("donor2");
        other.setKeycloakUserId(OTHER_SUB);
        return donorRepository.save(other);
    }

    // =====================================================================
    // POST /api/v1/donors
    // =====================================================================

    @Test
    void create_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/donors")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isUnauthorized());
        assertThat(donorRepository.count()).isZero();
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

    @Test
    void create_asDonor_returns201() throws Exception {
        mockMvc.perform(post("/api/v1/donors").with(donorToken())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.cin").value("12345678"));

        assertThat(donorRepository.findByKeycloakUsername("donor1"))
                .hasValueSatisfying(d -> assertThat(d.getKeycloakUserId()).isEqualTo(SUB));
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

    // =====================================================================
    // GET /api/v1/donors/me
    // =====================================================================

    @Test
    void me_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/donors/me"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "ADMIN"})
    void me_withoutDonorRole_returns403(String role) throws Exception {
        mockMvc.perform(get("/api/v1/donors/me").with(as(role)))
                .andExpect(status().isForbidden());
    }

    @Test
    void me_asDonor_returns200() throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(get("/api/v1/donors/me").with(donorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(own.getId()));
    }

    // Realm recréé : sub différent => 409 Problem Details, jamais 500
    @Test
    void me_withDifferentSub_returns409WithCode() throws Exception {
        Donor own = newDonor("donor1");
        own.setKeycloakUserId(OTHER_SUB);
        donorRepository.save(own);

        mockMvc.perform(get("/api/v1/donors/me").with(donorToken()))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DONOR_IDENTITY_MISMATCH"));
    }

    // =====================================================================
    // GET /api/v1/donors/me/eligibility (lot B1)
    // =====================================================================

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
        Donor own = saveOwnDonor();

        mockMvc.perform(get("/api/v1/donors/me/eligibility").with(donorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.donorId").value(own.getId()))
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.reason").value("OK"))
                .andExpect(jsonPath("$.nextEligibleDate").doesNotExist());
    }

    @Test
    void myEligibility_withDifferentSub_returns409WithCode() throws Exception {
        Donor own = newDonor("donor1");
        own.setKeycloakUserId(OTHER_SUB);
        donorRepository.save(own);

        mockMvc.perform(get("/api/v1/donors/me/eligibility").with(donorToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DONOR_IDENTITY_MISMATCH"));
    }

    // =====================================================================
    // PUT /api/v1/donors/me (lot B4) et bornes de position
    // =====================================================================

    private static String donorAt(String latitude, String longitude) {
        return """
                {"fullName":"Youssef Ben Ali","email":"donor1@damlink.test","cin":"87654321",
                 "bloodGroup":"O_NEG","city":"Tunis","latitude":%s,"longitude":%s}
                """.formatted(latitude, longitude);
    }

    @Test
    void updateMe_withoutToken_returns401() throws Exception {
        mockMvc.perform(put("/api/v1/donors/me")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "ADMIN"})
    void updateMe_withoutDonorRole_returns403(String role) throws Exception {
        mockMvc.perform(put("/api/v1/donors/me").with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isForbidden());
        nothingPublished();
    }

    // Le littéral /me n'est pas capturé par /{id} ; les bornes elles-mêmes sont acceptées
    @Test
    void updateMe_asDonor_atBounds_returns200() throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(put("/api/v1/donors/me").with(donorToken())
                        .contentType(MediaType.APPLICATION_JSON).content(donorAt("-90", "180")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(own.getId()))
                .andExpect(jsonPath("$.latitude").value(-90.0))
                .andExpect(jsonPath("$.longitude").value(180.0));
        assertThat(reload(own).getCin()).isEqualTo("87654321");
    }

    @ParameterizedTest
    @CsvSource({"90.01,10,latitude", "-90.01,10,latitude", "36,180.01,longitude", "36,-180.01,longitude"})
    void updateMe_outOfBounds_returns400WithCode(String latitude, String longitude, String field) throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(put("/api/v1/donors/me").with(donorToken())
                        .contentType(MediaType.APPLICATION_JSON).content(donorAt(latitude, longitude)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value(field));
        assertThat(reload(own).getCin()).isEqualTo("CIN-donor1");
        nothingPublished();
    }

    // =====================================================================
    // GET /api/v1/donors
    // =====================================================================

    @Test
    void list_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/donors"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void list_asDonor_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/donors").with(as("DONOR")))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "ADMIN"})
    void list_asStaff_returns200(String role) throws Exception {
        saveOwnDonor();

        mockMvc.perform(get("/api/v1/donors").with(as(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    // =====================================================================
    // GET /api/v1/donors/{id}/eligibility
    // =====================================================================

    @Test
    void eligibility_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/donors/1/eligibility"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"LAB_TECHNICIAN", "HOSPITAL"})
    void eligibility_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(get("/api/v1/donors/1/eligibility").with(as(role)))
                .andExpect(status().isForbidden());
    }

    // Propriété des données : le donneur d'un autre => 403 avec code stable
    @Test
    void eligibility_ofAnotherDonor_returns403WithCode() throws Exception {
        saveOwnDonor();
        Donor other = saveOtherDonor();

        mockMvc.perform(get("/api/v1/donors/{id}/eligibility", other.getId()).with(donorToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DONOR_NOT_OWNED"));
    }

    @Test
    void eligibility_ofOwnProfile_asDonor_returns200() throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(get("/api/v1/donors/{id}/eligibility", own.getId()).with(donorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.donorId").value(own.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "ADMIN"})
    void eligibility_asStaff_returns200(String role) throws Exception {
        Donor other = saveOtherDonor();

        mockMvc.perform(get("/api/v1/donors/{id}/eligibility", other.getId()).with(as(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true));
    }

    // =====================================================================
    // POST /api/v1/donors/{id}/deferrals
    // =====================================================================

    @Test
    void addDeferral_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/donors/1/deferrals")
                        .contentType(MediaType.APPLICATION_JSON).content(deferral()))
                .andExpect(status().isUnauthorized());
    }

    // Seul COLLECTION_AGENT peut ajourner un donneur
    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "ADMIN"})
    void addDeferral_withoutCollectionAgentRole_returns403(String role) throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(post("/api/v1/donors/{id}/deferrals", own.getId())
                        .with(as(role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(deferral()))
                .andExpect(status().isForbidden());
        assertThat(deferralRepository.findByDonorId(own.getId())).isEmpty();
    }

    @Test
    void addDeferral_asCollectionAgent_returns201() throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(post("/api/v1/donors/{id}/deferrals", own.getId())
                        .with(as("COLLECTION_AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(deferral()))
                .andExpect(status().isCreated());
        assertThat(deferralRepository.findByDonorId(own.getId())).hasSize(1);
    }

    // =====================================================================
    // PUT /api/v1/donors/{id}
    // =====================================================================

    @Test
    void update_withoutToken_returns401() throws Exception {
        mockMvc.perform(put("/api/v1/donors/1")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"LAB_TECHNICIAN", "HOSPITAL"})
    void update_withWrongRole_returns403(String role) throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(put("/api/v1/donors/{id}", own.getId()).with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isForbidden());
        assertThat(reload(own).getCin()).isEqualTo("CIN-donor1");
    }

    @Test
    void update_ofAnotherDonor_returns403WithCode() throws Exception {
        saveOwnDonor();
        Donor other = saveOtherDonor();

        mockMvc.perform(put("/api/v1/donors/{id}", other.getId()).with(donorToken())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DONOR_NOT_OWNED"));
        assertThat(reload(other).getCin()).isEqualTo("CIN-donor2");
    }

    @Test
    void update_ofOwnProfile_asDonor_returns200() throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(put("/api/v1/donors/{id}", own.getId()).with(donorToken())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cin").value("12345678"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "ADMIN"})
    void update_asStaff_returns200(String role) throws Exception {
        Donor other = saveOtherDonor();

        mockMvc.perform(put("/api/v1/donors/{id}", other.getId()).with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_DONOR))
                .andExpect(status().isOk());
        assertThat(reload(other).getCin()).isEqualTo("12345678");
    }

    // =====================================================================
    // DELETE /api/v1/donors/{id}
    // =====================================================================

    @Test
    void delete_withoutToken_returns401() throws Exception {
        mockMvc.perform(delete("/api/v1/donors/1"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"LAB_TECHNICIAN", "HOSPITAL"})
    void delete_withWrongRole_returns403(String role) throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(delete("/api/v1/donors/{id}", own.getId()).with(as(role)))
                .andExpect(status().isForbidden());
        assertThat(donorRepository.existsById(own.getId())).isTrue();
    }

    @Test
    void delete_ofAnotherDonor_returns403WithCode() throws Exception {
        saveOwnDonor();
        Donor other = saveOtherDonor();

        mockMvc.perform(delete("/api/v1/donors/{id}", other.getId()).with(donorToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DONOR_NOT_OWNED"));
        assertThat(donorRepository.existsById(other.getId())).isTrue();
    }

    @Test
    void create_withMalformedJson_returns400MalformedJson() throws Exception {
        mockMvc.perform(post("/api/v1/donors").with(donorToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{ invalide"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void eligibility_withNonNumericId_returns400WithField() throws Exception {
        mockMvc.perform(get("/api/v1/donors/abc/eligibility").with(as("ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("id"));
    }

    // Désactivation (contrat §2.3) : ce que MS2 lit ensuite avec le jeton du donneur
    @Test
    void myEligibility_afterDeactivation_isInactive() throws Exception {
        Donor own = saveOwnDonor();
        mockMvc.perform(delete("/api/v1/donors/{id}", own.getId()).with(donorToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/donors/me/eligibility").with(donorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.reason").value("INACTIVE"));
    }

    @Test
    void delete_ofOwnProfile_asDonor_returns204() throws Exception {
        Donor own = saveOwnDonor();

        mockMvc.perform(delete("/api/v1/donors/{id}", own.getId()).with(donorToken()))
                .andExpect(status().isNoContent());
        assertThat(donorRepository.findById(own.getId()).orElseThrow().getStatus()).isEqualTo(DonorStatus.INACTIVE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "ADMIN"})
    void delete_asStaff_returns204(String role) throws Exception {
        Donor other = saveOtherDonor();

        mockMvc.perform(delete("/api/v1/donors/{id}", other.getId()).with(as(role)))
                .andExpect(status().isNoContent());
        assertThat(donorRepository.findById(other.getId()).orElseThrow().getStatus()).isEqualTo(DonorStatus.INACTIVE);
    }
}
