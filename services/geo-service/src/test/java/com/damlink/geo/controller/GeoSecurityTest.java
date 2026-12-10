package com.damlink.geo.controller;

import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.EmergencyAlert;
import com.damlink.geo.repository.AlertRecipientRepository;
import com.damlink.geo.repository.DonorLocationRepository;
import com.damlink.geo.repository.EmergencyAlertRepository;
import com.damlink.geo.repository.ProcessedEventRepository;
import com.damlink.geo.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Optional;

import static com.damlink.geo.support.TestData.alert;
import static com.damlink.geo.support.TestData.view;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sécurité par rôle des 5 endpoints de MS7 (contrat §4, guide §13.1 et annexe A8) : 401 sans
 * jeton, 403 avec un rôle non listé (aucun accès aux données), 200 avec chaque rôle autorisé ;
 * contrôle de propriété de /geo/alerts/me sur le claim preferred_username.
 */
@ServiceIntegrationTest
class GeoSecurityTest {

    private static final String ALERTS = "/api/v1/geo/alerts";
    private static final String ALERT_3 = ALERTS + "/3";
    private static final String STATUS_3 = ALERTS + "/3/status";
    private static final String MY_ALERTS = ALERTS + "/me";
    private static final String NEARBY = "/api/v1/geo/donors/nearby";
    private static final String CLOSE_BODY = "{\"status\":\"CLOSED\",\"reason\":\"Stock reconstitue\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EmergencyAlertRepository alertRepository;
    @MockitoBean
    private AlertRecipientRepository recipientRepository;
    @MockitoBean
    private DonorLocationRepository donorLocationRepository;
    @MockitoBean
    private ProcessedEventRepository processedEventRepository;

    // ---------- 401 sans jeton ----------

    @Test
    void everyEndpoint_withoutToken_returns401() throws Exception {
        mvc.perform(get(ALERTS)).andExpect(status().isUnauthorized());
        mvc.perform(get(ALERT_3)).andExpect(status().isUnauthorized());
        mvc.perform(closeRequest()).andExpect(status().isUnauthorized());
        mvc.perform(get(MY_ALERTS)).andExpect(status().isUnauthorized());
        mvc.perform(nearbyRequest()).andExpect(status().isUnauthorized());
        verifyNoInteractions(alertRepository, recipientRepository, donorLocationRepository);
    }

    // ---------- GET /geo/alerts ----------

    @Test
    void listAlerts_asDonor_returns403() throws Exception {
        mvc.perform(get(ALERTS).with(as("DONOR"))).andExpect(status().isForbidden());
        verifyNoInteractions(alertRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"STOCK_MANAGER", "ADMIN", "COLLECTION_AGENT"})
    void listAlerts_withReadRole_returns200(String role) throws Exception {
        when(alertRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(alert(3L, AlertStatus.OPEN)), Pageable.ofSize(20), 1));

        mvc.perform(get(ALERTS).with(as(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(3));
    }

    // ---------- GET /geo/alerts/{id} ----------

    @Test
    void getAlert_asDonor_returns403() throws Exception {
        mvc.perform(get(ALERT_3).with(as("DONOR"))).andExpect(status().isForbidden());
        verifyNoInteractions(alertRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"STOCK_MANAGER", "ADMIN", "COLLECTION_AGENT"})
    void getAlert_withReadRole_returns200(String role) throws Exception {
        when(alertRepository.findById(3L)).thenReturn(Optional.of(alert(3L, AlertStatus.OPEN)));

        mvc.perform(get(ALERT_3).with(as(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipients[0].keycloakUsername").value("donor1"));
    }

    // ---------- PATCH /geo/alerts/{id}/status ----------

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "DONOR"})
    void closeAlert_withoutCloseRole_returns403(String role) throws Exception {
        mvc.perform(closeRequest().with(as(role))).andExpect(status().isForbidden());
        verifyNoInteractions(alertRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"STOCK_MANAGER", "ADMIN"})
    void closeAlert_withCloseRole_returns200(String role) throws Exception {
        when(alertRepository.findById(3L)).thenReturn(Optional.of(alert(3L, AlertStatus.OPEN)));
        when(alertRepository.saveAndFlush(any(EmergencyAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(closeRequest().with(as(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    // ---------- GET /geo/alerts/me ----------

    @ParameterizedTest
    @ValueSource(strings = {"STOCK_MANAGER", "ADMIN"})
    void myAlerts_withoutDonorRole_returns403(String role) throws Exception {
        mvc.perform(get(MY_ALERTS).with(as(role))).andExpect(status().isForbidden());
        verifyNoInteractions(recipientRepository);
    }

    @Test
    void myAlerts_asDonor1_returnsOpenONegAlert() throws Exception {
        EmergencyAlert oNeg = alert(3L, AlertStatus.OPEN);
        when(recipientRepository.findByUsernameAndAlertStatus("donor1", AlertStatus.OPEN)).thenReturn(oNeg.getRecipients());

        mvc.perform(get(MY_ALERTS).with(donor("donor1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].alertId").value(3))
                .andExpect(jsonPath("$[0].bloodGroup").value("O_NEG"))
                .andExpect(jsonPath("$[0].distanceKm").value(3.01));
    }

    @Test
    void myAlerts_asDonor2_returnsEmptyList() throws Exception {
        EmergencyAlert oNeg = alert(3L, AlertStatus.OPEN);
        when(recipientRepository.findByUsernameAndAlertStatus("donor1", AlertStatus.OPEN)).thenReturn(oNeg.getRecipients());

        mvc.perform(get(MY_ALERTS).with(donor("donor2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void myAlerts_closedAlert_isNotReturned() throws Exception {
        EmergencyAlert closed = alert(4L, AlertStatus.CLOSED);
        when(recipientRepository.findByUsernameAndAlertStatus(eq("donor1"), any())).thenReturn(closed.getRecipients());

        mvc.perform(get(MY_ALERTS).with(donor("donor1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void myAlerts_withoutPreferredUsernameClaim_returnsEmptyList() throws Exception {
        mvc.perform(get(MY_ALERTS).with(as("DONOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        verifyNoInteractions(recipientRepository);
    }

    // ---------- GET /geo/donors/nearby ----------

    @Test
    void nearby_asDonor_returns403() throws Exception {
        mvc.perform(nearbyRequest().with(as("DONOR"))).andExpect(status().isForbidden());
        verifyNoInteractions(donorLocationRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"STOCK_MANAGER", "ADMIN", "COLLECTION_AGENT"})
    void nearby_withReadRole_returns200(String role) throws Exception {
        when(donorLocationRepository.findNearby(anyDouble(), anyDouble(), anyDouble(), any(), any(), anyInt()))
                .thenReturn(List.of(view(1L, "donor1", BloodGroup.O_NEG, 3.0056, null)));

        mvc.perform(nearbyRequest().with(as(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].keycloakUsername").value("donor1"));
    }

    // ---------- outils ----------

    private static MockHttpServletRequestBuilder closeRequest() {
        return patch(STATUS_3).contentType(APPLICATION_JSON).content(CLOSE_BODY);
    }

    private static MockHttpServletRequestBuilder nearbyRequest() {
        return get(NEARBY).param("lat", "36.8065").param("lon", "10.1815").param("bloodGroup", "O_NEG");
    }

    /** Jeton avec le rôle de realm donné, sans claim preferred_username. */
    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    /** Jeton DONOR avec le claim preferred_username (convention demo-data §4). */
    private static RequestPostProcessor donor(String username) {
        return jwt().jwt(j -> j.claim("preferred_username", username))
                .authorities(new SimpleGrantedAuthority("ROLE_DONOR"));
    }
}
