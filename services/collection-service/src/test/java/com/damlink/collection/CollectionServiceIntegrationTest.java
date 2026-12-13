package com.damlink.collection;

import com.damlink.collection.dto.*;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.enums.BloodGroup;
import com.damlink.collection.feign.DonorClient;
import com.damlink.collection.feign.DonorEligibilityResponse;
import com.damlink.collection.messaging.DonationCollectedEvent;
import com.damlink.collection.messaging.RabbitMQConfig;
import com.damlink.collection.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CollectionServiceIntegrationTest {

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

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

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
        when(donorClient.checkEligibility(42L))
                .thenReturn(new DonorEligibilityResponse(42L, true, null, "O_POS", true));

        MvcResult apptRes = mockMvc.perform(post("/api/v1/appointments")
                        .with(jwt().jwt(j -> j.subject("42").claim("donorId", 42L))
                                .authorities(new SimpleGrantedAuthority("ROLE_DONOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateAppointmentRequest(slotId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.donorId").value(42))
                .andReturn();
        Long appointmentId = readId(apptRes);

        // 5. DONOR consulte ses rendez-vous
        mockMvc.perform(get("/api/v1/appointments/me")
                        .with(jwt().jwt(j -> j.subject("42").claim("donorId", 42L))
                                .authorities(new SimpleGrantedAuthority("ROLE_DONOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(appointmentId));

        // 6. COLLECTION_AGENT enregistre le prélèvement -> 201 + événement RabbitMQ
        CreateDonationRequest donationReq = new CreateDonationRequest(appointmentId, BloodGroup.O_POS, 450);
        mockMvc.perform(post("/api/v1/donations")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COLLECTION_AGENT")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(donationReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bagCode").isNotEmpty())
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
    }

    @Test
    void booking_whenDonorIneligible_shouldReturn409() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkEligibility(10L))
                .thenReturn(new DonorEligibilityResponse(10L, false, "Délai minimum non respecté", "A_POS", true));

        mockMvc.perform(post("/api/v1/appointments")
                        .with(jwt().jwt(j -> j.subject("10").claim("donorId", 10L))
                                .authorities(new SimpleGrantedAuthority("ROLE_DONOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateAppointmentRequest(slotId))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DONOR_NOT_ELIGIBLE"));
    }

    @Test
    void booking_whenDonorServiceDown_shouldFallbackToPendingVerification() throws Exception {
        Long slotId = createSingleSlot(3);
        when(donorClient.checkEligibility(15L))
                .thenReturn(DonorEligibilityResponse.unavailable(15L));

        mockMvc.perform(post("/api/v1/appointments")
                        .with(jwt().jwt(j -> j.subject("15").claim("donorId", 15L))
                                .authorities(new SimpleGrantedAuthority("ROLE_DONOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateAppointmentRequest(slotId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"));
    }

    @Test
    void donorCancelAppointment_shouldReleaseSlotCapacity() throws Exception {
        Long slotId = createSingleSlot(1);
        when(donorClient.checkEligibility(20L))
                .thenReturn(new DonorEligibilityResponse(20L, true, null, "B_POS", true));

        MvcResult apptRes = mockMvc.perform(post("/api/v1/appointments")
                        .with(jwt().jwt(j -> j.subject("20").claim("donorId", 20L))
                                .authorities(new SimpleGrantedAuthority("ROLE_DONOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateAppointmentRequest(slotId))))
                .andExpect(status().isCreated())
                .andReturn();
        Long appointmentId = readId(apptRes);

        mockMvc.perform(patch("/api/v1/appointments/{id}/status", appointmentId)
                        .with(jwt().jwt(j -> j.subject("20").claim("donorId", 20L))
                                .authorities(new SimpleGrantedAuthority("ROLE_DONOR")))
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
