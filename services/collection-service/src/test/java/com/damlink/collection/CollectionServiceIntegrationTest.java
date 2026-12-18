package com.damlink.collection;

import com.damlink.collection.exception.RemoteRequestRejectedException;
import java.time.Instant;
import java.time.Year;
import com.damlink.collection.dto.*;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.enums.BloodGroup;
import com.damlink.collection.exception.DonorServiceUnavailableException;
import com.damlink.collection.exception.ResourceNotFoundException;
import com.damlink.collection.exception.UpstreamAuthException;
import com.damlink.collection.feign.DonorClient;
import com.damlink.collection.feign.DonorEligibilityResponse;
import com.damlink.collection.messaging.DonationCollectedEvent;
import com.damlink.collection.messaging.RabbitMQConfig;
import com.damlink.collection.repository.*;
import com.damlink.collection.support.ServiceIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ServiceIntegrationTest
class CollectionServiceIntegrationTest {

    // sub Keycloak réalistes (UUID) ; aucun claim donorId fabriqué
    private static final String DONOR_SUB = "5b0c7f0e-3a51-4c43-9d7e-2f6a1c9b8e01";
    private static final String OTHER_DONOR_SUB = "9e2d4a6b-71c8-4f05-b3aa-0c1d2e3f4a5b";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DonationRepository donationRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private SlotRepository slotRepository;

    @Autowired
    private CollectionSiteRepository siteRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @MockitoBean
    private DonorClient donorClient;

    // Mock fourni par @ServiceIntegrationTest
    @Autowired
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void cleanDatabase() {
        donationRepository.deleteAll();
        appointmentRepository.deleteAll();
        slotRepository.deleteAll();
        siteRepository.deleteAll();
        campaignRepository.deleteAll();
    }

    @Test
    void fullCollectionWorkflow_shouldSucceedAndPublishEvent() throws Exception {
        // 1. ADMIN crée une campagne
        CreateCampaignRequest campaignReq = new CreateCampaignRequest(
                "Campagne Nationale Printemps",
                "Collecte mobile",
                LocalDate.now(),
                LocalDate.now().plusDays(10)
        );
        MvcResult campaignRes = mockMvc.perform(post("/api/v1/campaigns")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(campaignReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Campagne Nationale Printemps"))
                .andReturn();
        Long campaignId = readId(campaignRes);

        // 2. ADMIN crée un site de collecte
        CreateSiteRequest siteReq = new CreateSiteRequest(
                "Centre CNTS Tunis",
                "Rue Jebel Lakhdar",
                "Tunis",
                36.8008,
                10.1706,
                campaignId
        );
        MvcResult siteRes = mockMvc.perform(post("/api/v1/sites")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(siteReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Centre CNTS Tunis"))
                .andReturn();
        Long siteId = readId(siteRes);

        // 3. COLLECTION_AGENT crée un créneau
        LocalDate slotDate = LocalDate.now().plusDays(2);
        CreateSlotRequest slotReq = new CreateSlotRequest(
                siteId,
                campaignId,
                slotDate,
                LocalTime.of(9, 0),
                LocalTime.of(10, 0),
                2
        );
        MvcResult slotRes = mockMvc.perform(post("/api/v1/slots")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COLLECTION_AGENT")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(slotReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.remainingCapacity").value(2))
                .andReturn();
        Long slotId = readId(slotRes);

        // 4. DONOR réserve un rendez-vous (MS1 retourne éligible)
        when(donorClient.checkMyEligibility())
                .thenReturn(new DonorEligibilityResponse(1L, true, "OK", null));

        MvcResult apptRes = mockMvc.perform(post("/api/v1/appointments")
                        .with(donor(DONOR_SUB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateAppointmentRequest(slotId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.donorId").value(1))
                .andExpect(jsonPath("$.donorSubject").doesNotExist())
                .andReturn();
        Long appointmentId = readId(apptRes);

        // 5. DONOR consulte ses rendez-vous
        mockMvc.perform(get("/api/v1/appointments/me")
                        .with(donor(DONOR_SUB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(appointmentId));

        // 6. COLLECTION_AGENT enregistre le prélèvement -> 201 + événement RabbitMQ
        CreateDonationRequest donationReq = new CreateDonationRequest(appointmentId, BloodGroup.O_POS, 450);
        mockMvc.perform(post("/api/v1/donations")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COLLECTION_AGENT")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(donationReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bagCode").value(org.hamcrest.Matchers.matchesPattern("^DL-" + Year.now(java.time.ZoneId.of("Africa/Tunis")) + "-\\d{6}$")))
                .andExpect(jsonPath("$.donorId").value(1))
                .andExpect(jsonPath("$.volumeMl").value(450));

        ArgumentCaptor<DonationCollectedEvent> eventCaptor = ArgumentCaptor.forClass(DonationCollectedEvent.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.EXCHANGE_NAME),
                eq(RabbitMQConfig.ROUTING_DONATION_COLLECTED),
                eventCaptor.capture()
        );
        DonationCollectedEvent published = eventCaptor.getValue();
        assertEquals(RabbitMQConfig.ROUTING_DONATION_COLLECTED, published.type());
        assertEquals("collection-service", published.source());
        assertEquals(1, published.version());
        assertNotNull(published.payload());
        assertNotNull(published.payload().collectedAt());
        assertEquals(BloodGroup.O_POS, published.payload().bloodGroup());
        assertEquals(1L, published.payload().donorId());
    }

    @Test
    void booking_whenDonorIneligible_shouldReturn409() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility())
                .thenReturn(new DonorEligibilityResponse(10L, false, "MIN_DELAY_NOT_ELAPSED", LocalDate.now().plusDays(20)));

        bookAs(DONOR_SUB, slotId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DONOR_NOT_ELIGIBLE"))
                .andExpect(jsonPath("$.detail").value("MIN_DELAY_NOT_ELAPSED"));

        assertEquals(0, appointmentRepository.count());
        assertEquals(0, slotRepository.findById(slotId).orElseThrow().getBookedCount());
    }

    @Test
    void booking_whenDonorServiceDown_shouldFallbackToPendingVerification() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility())
                .thenThrow(new DonorServiceUnavailableException("donor-service injoignable", null));

        MvcResult res = bookAs(DONOR_SUB, slotId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.donorId").doesNotExist())
                .andExpect(jsonPath("$.statusReason").isNotEmpty())
                .andReturn();

        assertNull(appointmentRepository.findById(readId(res)).orElseThrow().getDonorId());
    }

    @Test
    void donorCancelAppointment_shouldReleaseSlotCapacity() throws Exception {
        Long slotId = createSingleSlot(1);
        when(donorClient.checkMyEligibility())
                .thenReturn(new DonorEligibilityResponse(20L, true, "OK", null));

        MvcResult apptRes = mockMvc.perform(post("/api/v1/appointments")
                        .with(donor(DONOR_SUB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateAppointmentRequest(slotId))))
                .andExpect(status().isCreated())
                .andReturn();
        Long appointmentId = readId(apptRes);

        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointmentId)
                        .with(donor(DONOR_SUB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAppointmentStatusRequest(AppointmentStatus.CANCELLED, "Empêchement")
                        )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/api/v1/sites/{id}/slots", slotRepository.findById(slotId).orElseThrow().getSite().getId())
                        .param("date", LocalDate.now().plusDays(1).toString())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_DONOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].remainingCapacity").value(1));
    }

    @Test
    void securityRbac_shouldEnforceRolesAndOwnership() throws Exception {
        // Requête sans JWT -> 401
        mockMvc.perform(get("/api/v1/campaigns"))
                .andExpect(status().isUnauthorized());

        // DONOR tente de créer une campagne -> 403
        CreateCampaignRequest campaignReq = new CreateCampaignRequest(
                "Campagne Non Autorisée",
                "Test RBAC",
                LocalDate.now(),
                LocalDate.now().plusDays(5)
        );
        mockMvc.perform(post("/api/v1/campaigns")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_DONOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(campaignReq)))
                .andExpect(status().isForbidden());
    }

    @Test
    void booking_whenUpstreamReturns401_shouldReturn401NotServiceUnavailable() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility())
                .thenThrow(new UpstreamAuthException(401, "Authentification rejetée par donor-service"));

        bookAs(DONOR_SUB, slotId)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        assertEquals(0, appointmentRepository.count());
    }

    @Test
    void booking_whenDonorProfileMissing_shouldReturn404DonorNotFound() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility())
                .thenThrow(new ResourceNotFoundException("DONOR_NOT_FOUND", "Aucun profil donneur"));

        bookAs(DONOR_SUB, slotId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DONOR_NOT_FOUND"));

        assertEquals(0, appointmentRepository.count());
    }

    @Test
    void booking_whenDonorServiceRejectsRequest_shouldRelay400AndCreateNothing() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility())
                .thenThrow(new RemoteRequestRejectedException(400, "VALIDATION_ERROR", "Champ invalide"));

        bookAs(DONOR_SUB, slotId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertEquals(0, appointmentRepository.count());
    }

    @Test
    void booking_whenDonorInactive_shouldReturn409() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility())
                .thenReturn(new DonorEligibilityResponse(1L, false, "INACTIVE", null));

        bookAs(DONOR_SUB, slotId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DONOR_NOT_ELIGIBLE"))
                .andExpect(jsonPath("$.detail").value("INACTIVE"));
    }

    // O3 : la réponse du PATCH contient l'updatedAt enregistré, pas l'ancien
    @Test
    void updateStatus_shouldReturnFreshUpdatedAt() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility()).thenReturn(new DonorEligibilityResponse(1L, true, "OK", null));
        Long id = readId(bookAs(DONOR_SUB, slotId).andExpect(status().isCreated()).andReturn());
        Instant before = Instant.now();

        MvcResult result = mockMvc.perform(patch("/api/v1/appointments/{id}/status", id)
                        .with(donor(DONOR_SUB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Instant updatedAt = Instant.parse(
                objectMapper.readTree(result.getResponse().getContentAsString()).get("updatedAt").asText());
        assertFalse(updatedAt.isBefore(before));
    }

    @Test
    void malformedJsonAndInvalidParameter_shouldReturn400WithStableCodes() throws Exception {
        mockMvc.perform(post("/api/v1/appointments").with(donor(DONOR_SUB))
                        .contentType(MediaType.APPLICATION_JSON).content("{ invalide"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
        mockMvc.perform(post("/api/v1/appointments").with(donor(DONOR_SUB))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("slotId"));
        mockMvc.perform(get("/api/v1/appointments/abc").with(donor(DONOR_SUB)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void otherDonor_shouldNotAccessAppointment() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility())
                .thenReturn(new DonorEligibilityResponse(1L, true, "OK", null));
        Long appointmentId = readId(bookAs(DONOR_SUB, slotId).andExpect(status().isCreated()).andReturn());

        // Le propriétaire voit son rendez-vous
        mockMvc.perform(get("/api/v1/appointments/{id}", appointmentId).with(donor(DONOR_SUB)))
                .andExpect(status().isOk());

        // Un autre donneur : 403 sur le détail et liste vide
        mockMvc.perform(get("/api/v1/appointments/{id}", appointmentId).with(donor(OTHER_DONOR_SUB)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/appointments/me").with(donor(OTHER_DONOR_SUB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Un autre donneur ne peut pas annuler le rendez-vous
        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointmentId)
                        .with(donor(OTHER_DONOR_SUB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAppointmentStatusRequest(AppointmentStatus.CANCELLED, null))))
                .andExpect(status().isForbidden());
    }

    @Test
    void agentConfirm_whenDonorIdUnresolved_shouldReturn409() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkMyEligibility())
                .thenThrow(new DonorServiceUnavailableException("donor-service injoignable", null));
        Long appointmentId = readId(bookAs(DONOR_SUB, slotId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andReturn());

        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointmentId)
                        .with(jwt().jwt(j -> j.subject("a7c3e9f1-0b2d-4e6f-8a1c-3d5e7f9b1c2d"))
                                .authorities(new SimpleGrantedAuthority("ROLE_COLLECTION_AGENT")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DONOR_ID_UNRESOLVED"));
    }

    private RequestPostProcessor donor(String subject) {
        return jwt().jwt(j -> j.subject(subject)).authorities(new SimpleGrantedAuthority("ROLE_DONOR"));
    }

    private ResultActions bookAs(String subject, Long slotId) throws Exception {
        return mockMvc.perform(post("/api/v1/appointments")
                .with(donor(subject))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateAppointmentRequest(slotId))));
    }

    private Long createSingleSlot(int capacity) throws Exception {
        MvcResult siteRes = mockMvc.perform(post("/api/v1/sites")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateSiteRequest("Site Test", "10 Avenue Habib Bourguiba", "Tunis", null, null, null)
                        )))
                .andExpect(status().isCreated())
                .andReturn();
        Long siteId = readId(siteRes);

        MvcResult slotRes = mockMvc.perform(post("/api/v1/slots")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COLLECTION_AGENT")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateSlotRequest(siteId, null, LocalDate.now().plusDays(1),
                                        LocalTime.of(10, 0), LocalTime.of(11, 0), capacity)
                        )))
                .andExpect(status().isCreated())
                .andReturn();
        return readId(slotRes);
    }

    private Long readId(MvcResult result) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.get("id").asLong();
    }
}
