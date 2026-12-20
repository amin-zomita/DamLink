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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Optional;

import static com.damlink.geo.support.TestData.alert;
import static com.damlink.geo.support.TestData.view;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrôleurs de MS7 (guide §13.1), repositories simulés : succès, 400, 404, 409. Les cas
 * 401 / 403 / 200 par rôle sont dans {@link GeoSecurityTest}.
 */
@ServiceIntegrationTest
class GeoControllerTest {

    private static final String ALERTS = "/api/v1/geo/alerts";
    private static final String NEARBY = "/api/v1/geo/donors/nearby";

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

    @Test
    void alerts_withoutToken_returns401() throws Exception {
        mvc.perform(get(ALERTS)).andExpect(status().isUnauthorized());
        mvc.perform(get(NEARBY).param("lat", "36.8").param("lon", "10.1").param("bloodGroup", "O_NEG"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listAlerts_returns200WithStablePageFormat() throws Exception {
        when(alertRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(alert(3L, AlertStatus.OPEN)), Pageable.ofSize(20), 1));

        mvc.perform(get(ALERTS).with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(3))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].recipientCount").value(1))
                .andExpect(jsonPath("$.content[0].compatibleGroups[0]").value("O_NEG"))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.size").value(20));
    }

    @Test
    void listAlerts_unknownStatusOrSizeAbove100_returns400ValidationError() throws Exception {
        mvc.perform(get(ALERTS).param("status", "FOO").with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("status"));
        mvc.perform(get(ALERTS).param("size", "101").with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void getAlert_returns200WithRecipients() throws Exception {
        when(alertRepository.findById(3L)).thenReturn(Optional.of(alert(3L, AlertStatus.OPEN)));

        mvc.perform(get(ALERTS + "/3").with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipients[0].keycloakUsername").value("donor1"))
                .andExpect(jsonPath("$.recipients[0].distanceKm").value(3.01));
    }

    @Test
    void getAlert_unknown_returns404NotFound() throws Exception {
        when(alertRepository.findById(99L)).thenReturn(Optional.empty());

        mvc.perform(get(ALERTS + "/99").with(as("STOCK_MANAGER")))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.instance").value(ALERTS + "/99"));
    }

    @Test
    void closeAlert_returns200_thenSecondClose409() throws Exception {
        EmergencyAlert open = alert(3L, AlertStatus.OPEN);
        when(alertRepository.findById(3L)).thenReturn(Optional.of(open));
        when(alertRepository.saveAndFlush(any(EmergencyAlert.class))).thenAnswer(inv -> inv.getArgument(0));
        String body = "{\"status\":\"CLOSED\",\"reason\":\"Stock reconstitue\"}";

        mvc.perform(patch(ALERTS + "/3/status").with(as("STOCK_MANAGER")).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());

        mvc.perform(patch(ALERTS + "/3/status").with(as("STOCK_MANAGER")).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    void closeAlert_withoutStatusOrUnknownEnum_returns400() throws Exception {
        mvc.perform(patch(ALERTS + "/3/status").with(as("ADMIN")).contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("status"));
        mvc.perform(patch(ALERTS + "/3/status").with(as("ADMIN")).contentType(APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void myAlerts_readsPreferredUsername() throws Exception {
        EmergencyAlert open = alert(3L, AlertStatus.OPEN);
        when(recipientRepository.findByUsernameAndAlertStatus("donor1", AlertStatus.OPEN)).thenReturn(open.getRecipients());

        mvc.perform(get(ALERTS + "/me").with(jwt().jwt(j -> j.claim("preferred_username", "donor1"))
                        .authorities(new SimpleGrantedAuthority("ROLE_DONOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].alertId").value(3))
                .andExpect(jsonPath("$[0].distanceKm").value(3.01))
                .andExpect(jsonPath("$[0].availableUnits").doesNotExist());
    }

    @Test
    void nearby_returns200SortedDonors() throws Exception {
        when(donorLocationRepository.findNearby(anyDouble(), anyDouble(), anyDouble(), any(), any(), anyInt()))
                .thenReturn(List.of(view(1L, "donor1", BloodGroup.O_NEG, 3.0056, null),
                        view(2L, "donor2", BloodGroup.A_POS, 6.0123, null)));

        mvc.perform(get(NEARBY).param("lat", "36.8065").param("lon", "10.1815").param("radiusKm", "10")
                        .param("bloodGroup", "A_POS").with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].donorId").value(1))
                .andExpect(jsonPath("$[0].distanceKm").value(3.01))
                .andExpect(jsonPath("$[1].keycloakUsername").value("donor2"));
    }

    @Test
    void nearby_radiusZero_returns400() throws Exception {
        nearbyExpect400("36.8", "10.1", "0", "O_NEG", "radiusKm");
    }

    @Test
    void nearby_latitude100_returns400() throws Exception {
        nearbyExpect400("100", "10.1", "10", "O_NEG", "lat");
    }

    @Test
    void nearby_unknownBloodGroup_returns400() throws Exception {
        nearbyExpect400("36.8", "10.1", "10", "XX", "bloodGroup");
    }

    @Test
    void nearby_radiusAboveMax_returns400() throws Exception {
        nearbyExpect400("36.8", "10.1", "150", "O_NEG", "radiusKm");
    }

    @Test
    void nearby_missingLat_returns400() throws Exception {
        mvc.perform(get(NEARBY).param("lon", "10.1").param("bloodGroup", "O_NEG").with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[*].field", hasItem("lat")));
    }

    private void nearbyExpect400(String lat, String lon, String radiusKm, String bloodGroup, String field) throws Exception {
        mvc.perform(get(NEARBY).param("lat", lat).param("lon", lon).param("radiusKm", radiusKm)
                        .param("bloodGroup", bloodGroup).with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[*].field", hasItem(field)));
    }

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
