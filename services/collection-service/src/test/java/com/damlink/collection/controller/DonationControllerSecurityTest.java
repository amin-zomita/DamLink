package com.damlink.collection.controller;

import com.damlink.collection.entity.Appointment;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.feign.DonorClient;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sécurité de POST /api/v1/donations (contrat collection-service §2). */
@ServiceIntegrationTest
class DonationControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CollectionSiteRepository siteRepository;

    @Autowired
    private SlotRepository slotRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    // Même jeu de mocks que les autres tests avec MS1 simulé : contexte Spring partagé
    @MockitoBean
    private DonorClient donorClient;

    private Appointment appointment;

    @BeforeEach
    void createConfirmedAppointment() {
        appointment = SecurityTestSupport.newAppointment(appointmentRepository,
                SecurityTestSupport.newSlot(siteRepository, slotRepository, 2),
                UUID.randomUUID().toString(), AppointmentStatus.CONFIRMED);
    }

    private String body() {
        return """
                {"appointmentId":%d,"bloodGroup":"O_NEG","volumeMl":450}""".formatted(appointment.getId());
    }

    @Test
    void recordDonation_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/donations").contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONOR", "LAB_TECHNICIAN", "STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT", "ADMIN"})
    void recordDonation_withWrongRole_returns403(String role) throws Exception {
        mockMvc.perform(post("/api/v1/donations").with(as(role))
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isForbidden());
    }

    @Test
    void recordDonation_asCollectionAgent_returns201() throws Exception {
        mockMvc.perform(post("/api/v1/donations").with(as("COLLECTION_AGENT"))
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isCreated());
    }
}
