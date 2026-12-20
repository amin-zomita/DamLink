package com.damlink.collection.controller;

import com.damlink.collection.entity.Appointment;
import com.damlink.collection.entity.Slot;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.feign.DonorClient;
import com.damlink.collection.feign.DonorEligibilityResponse;
import com.damlink.collection.repository.AppointmentRepository;
import com.damlink.collection.repository.CollectionSiteRepository;
import com.damlink.collection.repository.SlotRepository;
import com.damlink.collection.support.SecurityTestSupport;
import com.damlink.collection.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static com.damlink.collection.support.SecurityTestSupport.as;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sécurité de /api/v1/appointments (contrat collection-service §2 et §2.1) : rôles et
 * propriété par sub (un DONOR ne voit ni ne modifie le rendez-vous d'un autre DONOR).
 */
@ServiceIntegrationTest
class AppointmentControllerSecurityTest {

    private static final String CANCEL = """
            {"status":"CANCELLED","statusReason":"Test"}""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CollectionSiteRepository siteRepository;

    @Autowired
    private SlotRepository slotRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    // MS1 simulé : aucun appel réseau
    @MockitoBean
    private DonorClient donorClient;

    private String ownerSub;
    private Slot slot;
    private Appointment appointment;

    @BeforeEach
    void createOwnedAppointment() {
        ownerSub = UUID.randomUUID().toString();
        slot = SecurityTestSupport.newSlot(siteRepository, slotRepository, 5);
        appointment = SecurityTestSupport.newAppointment(appointmentRepository, slot, ownerSub,
                AppointmentStatus.CONFIRMED);
    }

    private String bookBody() {
        return "{\"slotId\":" + slot.getId() + "}";
    }

    // ---------- POST /appointments : DONOR ----------
    @Test
    void book_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON).content(bookBody()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT", "ADMIN"})
    void book_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(post("/api/v1/appointments").with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(bookBody()))
                .andExpect(status().isForbidden());
    }

    @Test
    void book_asDonor_returns201() throws Exception {
        when(donorClient.checkMyEligibility()).thenReturn(new DonorEligibilityResponse(7L, true, "OK", null));
        mockMvc.perform(post("/api/v1/appointments").with(as("DONOR"))
                        .contentType(MediaType.APPLICATION_JSON).content(bookBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.donorId").value(7));
    }

    // ---------- GET /appointments/me : DONOR ----------
    @Test
    void getMine_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/me"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT", "ADMIN"})
    void getMine_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(get("/api/v1/appointments/me").with(as(role)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getMine_asDonor_returnsOnlyOwnAppointments() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/me").with(as("DONOR", ownerSub)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(appointment.getId()));
    }

    // ---------- GET /appointments/{id} : DONOR (propriétaire), COLLECTION_AGENT, QUALITY_AGENT ----------
    @Test
    void getById_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/{id}", appointment.getId()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "ADMIN"})
    void getById_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(get("/api/v1/appointments/{id}", appointment.getId()).with(as(role)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getById_asOtherDonor_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/{id}", appointment.getId())
                        .with(as("DONOR", UUID.randomUUID().toString())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void getById_asOwnerDonor_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/{id}", appointment.getId()).with(as("DONOR", ownerSub)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLLECTION_AGENT", "QUALITY_AGENT"})
    void getById_asStaff_returns200(String role) throws Exception {
        mockMvc.perform(get("/api/v1/appointments/{id}", appointment.getId()).with(as(role)))
                .andExpect(status().isOk());
    }

    // ---------- PATCH /appointments/{id}/status : DONOR (annulation du sien), COLLECTION_AGENT ----------
    @Test
    void updateStatus_withoutToken_returns401() throws Exception {
        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointment.getId())
                        .contentType(MediaType.APPLICATION_JSON).content(CANCEL))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT", "ADMIN"})
    void updateStatus_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointment.getId()).with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(CANCEL))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateStatus_asOtherDonor_returns403() throws Exception {
        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointment.getId())
                        .with(as("DONOR", UUID.randomUUID().toString()))
                        .contentType(MediaType.APPLICATION_JSON).content(CANCEL))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void updateStatus_asOwnerDonor_returns200() throws Exception {
        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointment.getId())
                        .with(as("DONOR", ownerSub))
                        .contentType(MediaType.APPLICATION_JSON).content(CANCEL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void updateStatus_asCollectionAgent_returns200() throws Exception {
        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointment.getId())
                        .with(as("COLLECTION_AGENT"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"NO_SHOW\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_SHOW"));
    }
}
