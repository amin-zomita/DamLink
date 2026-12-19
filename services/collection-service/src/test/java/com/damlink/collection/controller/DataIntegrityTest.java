package com.damlink.collection.controller;

import com.damlink.collection.entity.Appointment;
import com.damlink.collection.entity.Slot;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.repository.AppointmentRepository;
import com.damlink.collection.repository.CollectionSiteRepository;
import com.damlink.collection.repository.SlotRepository;
import com.damlink.collection.service.BagCodeGenerator;
import com.damlink.collection.support.SecurityTestSupport;
import com.damlink.collection.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contraintes de la base : jamais 500 pour un doublon ou une valeur trop longue (guide §9). */
@ServiceIntegrationTest
class DataIntegrityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CollectionSiteRepository siteRepository;

    @Autowired
    private SlotRepository slotRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @MockitoBean
    private BagCodeGenerator bagCodeGenerator;

    @Test
    void duplicateBagCodeReturns409() throws Exception {
        // Même code de poche deux fois : seule la contrainte unique de la base arrête la seconde écriture.
        when(bagCodeGenerator.next(any())).thenReturn("DL-2026-899998");
        Slot slot = SecurityTestSupport.newSlot(siteRepository, slotRepository, 2);
        recordDonation(slot, "sub-integrity-1").andExpect(status().isCreated());
        recordDonation(slot, "sub-integrity-2")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UNIQUE_CONSTRAINT_VIOLATION"));
    }

    @Test
    void tooLongValueReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/sites")
                        .with(SecurityTestSupport.as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + "x".repeat(300) + "\",\"address\":\"1 rue Test\",\"city\":\"Tunis\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("corps"));
    }

    private ResultActions recordDonation(Slot slot, String subject) throws Exception {
        Appointment appointment = SecurityTestSupport.newAppointment(
                appointmentRepository, slot, subject, AppointmentStatus.CONFIRMED);
        return mockMvc.perform(post("/api/v1/donations")
                .with(SecurityTestSupport.as("COLLECTION_AGENT"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"appointmentId\":" + appointment.getId() + ",\"bloodGroup\":\"O_POS\",\"volumeMl\":450}"));
    }
}
