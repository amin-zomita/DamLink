package com.damlink.donor.controller;

import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.support.DonorTestSupport;
import com.damlink.donor.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Entrées invalides (lot B8) : tri sur une propriété non autorisée et texte trop long => 400 VALIDATION_ERROR. */
@ServiceIntegrationTest
class DonorInputValidationTest extends DonorTestSupport {

    @Autowired
    private MockMvc mockMvc;

    private static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject(SUB).claim("preferred_username", "donor1"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    // =====================================================================
    // Tri de GET /api/v1/donors
    // =====================================================================

    private static ResultActions expectInvalidField(ResultActions result, String field) throws Exception {
        return result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    // keycloakUserId et publishedEligible existent dans l'entité mais ne sont pas exposés par l'API
    @ParameterizedTest
    @ValueSource(strings = {"foo", "foo,desc", "foo.bar", "foo()", "city.foo", "FULLNAME", "keycloakUserId",
            "keycloakUsername", "publishedEligible"})
    void list_sortedByForbiddenProperty_returns400(String sort) throws Exception {
        donorRepository.save(newDonor("donor1"));

        expectInvalidField(mockMvc.perform(get("/api/v1/donors").param("sort", sort).with(as("ADMIN"))), "sort");
    }

    @Test
    void list_withOneForbiddenSortAmongSeveral_returns400() throws Exception {
        expectInvalidField(mockMvc.perform(get("/api/v1/donors").param("sort", "city,asc", "foo,desc")
                .with(as("ADMIN"))), "sort");
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "fullName", "email", "cin", "bloodGroup", "city", "latitude", "longitude",
            "lastDonationDate", "nextEligibleDate", "status"})
    void list_sortedByExposedProperty_returns200(String property) throws Exception {
        donorRepository.save(newDonor("donor1"));

        for (String sort : new String[]{property, property + ",desc"}) {
            mockMvc.perform(get("/api/v1/donors").param("sort", sort).with(as("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1));
        }
    }

    // lower() sur une colonne non textuelle donnait 500 : l'option est refusée sur toutes les propriétés
    @ParameterizedTest
    @ValueSource(strings = {"id", "latitude", "lastDonationDate", "bloodGroup", "city"})
    void list_sortedWithIgnoreCase_returns400(String property) throws Exception {
        expectInvalidField(mockMvc.perform(get("/api/v1/donors").param("sort", property + ",asc,ignorecase")
                .with(as("ADMIN"))), "sort");
    }

    @Test
    void list_withSeveralSorts_appliesThemInOrder() throws Exception {
        Donor sfax = newDonor("donor1");
        sfax.setCity("Sfax");
        donorRepository.save(sfax);
        donorRepository.save(newDonor("donor2"));
        donorRepository.save(newDonor("donor3"));

        mockMvc.perform(get("/api/v1/donors").param("sort", "city,asc", "cin,desc").with(as("COLLECTION_AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].cin").value("CIN-donor1"))
                .andExpect(jsonPath("$.content[1].cin").value("CIN-donor3"))
                .andExpect(jsonPath("$.content[2].cin").value("CIN-donor2"));
    }

    // Le rôle est contrôlé avant le tri
    @Test
    void list_asDonor_withUnknownSort_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/donors").param("sort", "foo").with(as("DONOR")))
                .andExpect(status().isForbidden());
    }

    // Critère de recherche : jamais enregistré, donc sans limite de longueur
    @Test
    void list_withVeryLongCity_returns200Empty() throws Exception {
        donorRepository.save(newDonor("donor1"));

        mockMvc.perform(get("/api/v1/donors").param("city", "x".repeat(300)).with(as("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    // =====================================================================
    // Longueur des textes : 255 accepté, 256 refusé
    // =====================================================================

    /** Corps valide dont un seul champ texte a la longueur demandée. */
    private static String donorWith(String field, int length) {
        return """
                {"fullName":"%s","email":"%s","cin":"%s","bloodGroup":"%s","city":"%s"}
                """.formatted(
                field.equals("fullName") ? "x".repeat(length) : "Amine Ben Salah",
                field.equals("email") ? email(length) : "amine@example.tn",
                field.equals("cin") ? "1".repeat(length) : "12345678",
                BloodGroup.O_NEG,
                field.equals("city") ? "x".repeat(length) : "Tunis");
    }

    /** Adresse bien formée (étiquettes de 63 caractères au plus) : seule la longueur peut être refusée. */
    private static String email(int length) {
        String start = "a".repeat(60) + "@" + ("b".repeat(60) + ".").repeat(3);
        return start + "c".repeat(length - start.length() - 3) + ".tn";
    }

    private static String deferral(int length) {
        return "{\"reason\":\"%s\",\"permanent\":true}".formatted("x".repeat(length));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fullName", "email", "cin", "city"})
    void create_textLength_255Accepted_256Refused(String field) throws Exception {
        expectInvalidField(mockMvc.perform(post("/api/v1/donors").with(as("DONOR"))
                .contentType(MediaType.APPLICATION_JSON).content(donorWith(field, 256))), field);
        assertThat(donorRepository.count()).isZero();
        nothingPublished();

        mockMvc.perform(post("/api/v1/donors").with(as("DONOR"))
                        .contentType(MediaType.APPLICATION_JSON).content(donorWith(field, 255)))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"fullName", "email", "cin", "city"})
    void update_textLength_255Accepted_256Refused(String field) throws Exception {
        Donor own = donorRepository.save(newDonor("donor1"));

        for (String path : new String[]{"/api/v1/donors/me", "/api/v1/donors/" + own.getId()}) {
            expectInvalidField(mockMvc.perform(put(path).with(as("DONOR"))
                    .contentType(MediaType.APPLICATION_JSON).content(donorWith(field, 256))), field);
            assertThat(reload(own).getFullName()).isEqualTo("Donneur donor1");
        }
        mockMvc.perform(put("/api/v1/donors/me").with(as("DONOR"))
                        .contentType(MediaType.APPLICATION_JSON).content(donorWith(field, 255)))
                .andExpect(status().isOk());
    }

    @Test
    void addDeferral_reasonLength_255Accepted_256Refused() throws Exception {
        Donor own = donorRepository.save(newDonor("donor1"));

        expectInvalidField(mockMvc.perform(post("/api/v1/donors/{id}/deferrals", own.getId())
                .with(as("COLLECTION_AGENT"))
                .contentType(MediaType.APPLICATION_JSON).content(deferral(256))), "reason");
        assertThat(deferralRepository.findByDonorId(own.getId())).isEmpty();

        mockMvc.perform(post("/api/v1/donors/{id}/deferrals", own.getId()).with(as("COLLECTION_AGENT"))
                        .contentType(MediaType.APPLICATION_JSON).content(deferral(255)))
                .andExpect(status().isCreated());
    }
}
