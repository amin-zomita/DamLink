package com.damlink.donor.messaging;

import com.damlink.donor.config.BusinessDates;
import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Deferral;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.domain.DonorStatus;
import com.damlink.donor.dto.CreateDeferralRequest;
import com.damlink.donor.dto.CreateDonorRequest;
import com.damlink.donor.dto.DonorResponse;
import com.damlink.donor.messaging.event.DonorSnapshotPayload;
import com.damlink.donor.messaging.event.EventEnvelope;
import com.damlink.donor.service.DonorService;
import com.damlink.donor.support.DonorTestSupport;
import com.damlink.donor.support.ServiceIntegrationTest;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Événements produits (contrat §4.1) : déclencheurs, publication après commit, payload exact. */
@ServiceIntegrationTest
class DonorEventPublicationTest extends DonorTestSupport {

    /** Copie du record DonorSnapshotPayload de MS7 (geo-service) : le message doit s'y lire strictement. */
    record GeoDonorSnapshotPayload(Long donorId, String keycloakUsername, BloodGroup bloodGroup,
                                   Double latitude, Double longitude, Boolean eligible,
                                   LocalDate nextEligibleDate, Instant occurredAt) {
    }

    @Autowired
    private DonorService donorService;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private Jackson2JsonMessageConverter messageConverter;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private MockMvc mockMvc;

    private static CreateDonorRequest request(String name, BloodGroup group, String city, Double lat, Double lon) {
        return new CreateDonorRequest(name, "donor1@damlink.test", "CIN-donor1", group, city, lat, lon);
    }

    private static CreateDonorRequest request() {
        return request("Donneur donor1", BloodGroup.O_NEG, "Tunis", 36.8335, 10.1815);
    }

    private Donor savedDonor() {
        return donorRepository.save(newDonor("donor1"));
    }

    // --- donor.registered ---

    @Test
    void create_publishesOnlyDonorRegistered_withCompleteState() {
        DonorResponse created = donorService.create(SUB, "donor1", request());

        EventEnvelope<?> envelope = onlyPublished("donor.registered");
        DonorSnapshotPayload payload = (DonorSnapshotPayload) envelope.payload();
        assertThat(envelope.source()).isEqualTo("donor-service");
        assertThat(envelope.version()).isEqualTo(1);
        assertThat(payload).isEqualTo(new DonorSnapshotPayload(created.id(), "donor1", BloodGroup.O_NEG,
                36.8335, 10.1815, true, null, envelope.occurredAt()));
        assertThat(envelope.occurredAt()).isEqualTo(envelope.occurredAt().truncatedTo(ChronoUnit.MILLIS));

        Donor donor = donorRepository.findById(created.id()).orElseThrow();
        assertThat(donor.getPublishedEligible()).isTrue();
        assertThat(donor.getPublishedNextEligibleDate()).isNull();
    }

    @Test
    void create_rolledBack_publishesNothing() {
        transactionTemplate.executeWithoutResult(status -> {
            donorService.create(SUB, "donor1", request());
            status.setRollbackOnly();
        });

        nothingPublished();
        assertThat(donorRepository.count()).isZero();
    }

    @Test
    void update_whenTransactionFails_publishesNothing() {
        Donor donor = savedDonor();
        loginAs("ADMIN", "admin1");

        // L'e-mail en double fait échouer la transaction après l'appel à publish()
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            donorService.update(donor.getId(), request("X", BloodGroup.A_POS, "Tunis", 1.0, 1.0));
            donorRepository.saveAndFlush(newDonor("donor1"));
        })).isInstanceOf(DataIntegrityViolationException.class);

        nothingPublished();
        assertThat(reload(donor).getBloodGroup()).isEqualTo(BloodGroup.O_NEG);
    }

    // --- donor.updated ---

    @Test
    void update_ofCityAndNameOnly_publishesNothing() {
        Donor donor = savedDonor();
        loginAs("ADMIN", "admin1");

        donorService.update(donor.getId(), request("Nouveau nom", BloodGroup.O_NEG, "Ariana", 36.8335, 10.1815));

        nothingPublished();
        assertThat(reload(donor).getCity()).isEqualTo("Ariana");
    }

    @Test
    void update_ofBloodGroup_publishesDonorUpdated() {
        Donor donor = savedDonor();
        loginAs("ADMIN", "admin1");

        donorService.update(donor.getId(), request("N", BloodGroup.A_POS, "Tunis", 36.8335, 10.1815));

        assertThat(onlySnapshot("donor.updated").bloodGroup()).isEqualTo(BloodGroup.A_POS);
    }

    @Test
    void update_withOmittedPosition_publishesDonorUpdatedWithoutPosition() {
        Donor donor = savedDonor();
        loginAs("ADMIN", "admin1");

        donorService.update(donor.getId(), request("N", BloodGroup.O_NEG, "Tunis", null, null));

        DonorSnapshotPayload payload = onlySnapshot("donor.updated");
        assertThat(payload.latitude()).isNull();
        assertThat(payload.longitude()).isNull();
    }

    /** PUT /me de bout en bout : HTTP, base (verrou et relecture réels), événement ; le "sub" est enregistré. */
    @Test
    void putMe_updatesOwnProfile_andPublishes() throws Exception {
        Donor donor = savedDonor();

        mockMvc.perform(put("/api/v1/donors/me")
                        .with(jwt().jwt(j -> j.subject(SUB).claim("preferred_username", "donor1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_DONOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                request("Youssef", BloodGroup.O_NEG, "Tunis", 36.85, 10.2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Youssef"))
                .andExpect(jsonPath("$.latitude").value(36.85))
                .andExpect(jsonPath("$.publishedEligible").doesNotExist());

        assertThat(onlySnapshot("donor.updated").latitude()).isEqualTo(36.85);
        Donor stored = reload(donor);
        assertThat(stored.getKeycloakUserId()).isEqualTo(SUB);
        assertThat(stored.getLongitude()).isEqualTo(10.2);
    }

    @Test
    void getMe_withRenamedLogin_updatesUsernameAndPublishesOnce() {
        Donor donor = newDonor("donor1");
        donor.setKeycloakUserId(SUB);
        donorRepository.save(donor);
        loginAs("DONOR", "donor1-renamed");

        donorService.getMe();
        donorService.getMe();

        assertThat(onlySnapshot("donor.updated").keycloakUsername()).isEqualTo("donor1-renamed");
        assertThat(reload(donor).getKeycloakUsername()).isEqualTo("donor1-renamed");
    }

    // --- donor.eligibility.changed ---

    @Test
    void addDeferral_active_publishesEligibilityChanged() {
        Donor donor = savedDonor();
        LocalDate today = BusinessDates.today();

        donorService.addDeferral(donor.getId(), new CreateDeferralRequest("Voyage", today, today.plusDays(9), false));

        DonorSnapshotPayload payload = onlySnapshot("donor.eligibility.changed");
        assertThat(payload.eligible()).isFalse();
        assertThat(payload.nextEligibleDate()).isEqualTo(today.plusDays(10));
        assertThat(payload.bloodGroup()).isEqualTo(BloodGroup.O_NEG);
        Donor stored = reload(donor);
        assertThat(stored.getStatus()).isEqualTo(DonorStatus.DEFERRED);
        assertThat(stored.getPublishedEligible()).isFalse();
        assertThat(stored.getPublishedNextEligibleDate()).isEqualTo(today.plusDays(10));
    }

    @Test
    void addDeferral_shorterThanMinDelay_keepsLatestDate() {
        LocalDate today = BusinessDates.today();
        Donor donor = newDonor("donor1");
        donor.setNextEligibleDate(today.plusDays(40));
        donorRepository.save(donor);

        donorService.addDeferral(donor.getId(), new CreateDeferralRequest("Voyage", today, today.plusDays(9), false));

        assertThat(onlySnapshot("donor.eligibility.changed").nextEligibleDate()).isEqualTo(today.plusDays(40));
    }

    @Test
    void addDeferral_permanent_publishesWithoutNextDate() {
        Donor donor = savedDonor();

        donorService.addDeferral(donor.getId(), new CreateDeferralRequest("Maladie", null, null, true));

        DonorSnapshotPayload payload = onlySnapshot("donor.eligibility.changed");
        assertThat(payload.eligible()).isFalse();
        assertThat(payload.nextEligibleDate()).isNull();
    }

    /** Désactivation (contrat §2.3) : historique conservé, événement publié même si le donneur était déjà ajourné. */
    @Test
    void deactivate_ofDeferredDonor_keepsHistoryAndPublishesOnce() {
        Donor donor = newDonor("donor1");
        donor.setStatus(DonorStatus.DEFERRED);
        donor.setPublishedEligible(false);
        donorRepository.save(donor);
        Deferral deferral = new Deferral();
        deferral.setDonor(donor);
        deferral.setReason("Définitif");
        deferral.setStartDate(BusinessDates.today());
        deferral.setPermanent(true);
        deferralRepository.save(deferral);
        loginAs("ADMIN", "admin1");

        donorService.deactivate(donor.getId());
        donorService.deactivate(donor.getId());

        DonorSnapshotPayload payload = onlySnapshot("donor.eligibility.changed");
        assertThat(payload.donorId()).isEqualTo(donor.getId());
        assertThat(payload.eligible()).isFalse();
        assertThat(payload.nextEligibleDate()).isNull();
        assertThat(reload(donor).getStatus()).isEqualTo(DonorStatus.INACTIVE);
        assertThat(deferralRepository.findByDonorId(donor.getId())).hasSize(1);
        // Le contrôle périodique ne réactive pas le donneur et ne publie rien de plus
        donorService.refreshEligibility(donor.getId());
        assertThat(reload(donor).getStatus()).isEqualTo(DonorStatus.INACTIVE);
        onlySnapshot("donor.eligibility.changed");
    }

    @Test
    void addDeferral_notStartedYet_publishesNothing() {
        Donor donor = savedDonor();
        LocalDate today = BusinessDates.today();

        donorService.addDeferral(donor.getId(),
                new CreateDeferralRequest("Voyage", today.plusDays(5), today.plusDays(9), false));

        nothingPublished();
    }

    // --- format du message ---

    @Test
    void message_hasExactContractFields_andIsReadableByGeoService() throws Exception {
        Donor donor = savedDonor();
        LocalDate today = BusinessDates.today();
        donorService.addDeferral(donor.getId(), new CreateDeferralRequest("Voyage", today, today.plusDays(9), false));
        EventEnvelope<?> published = onlyPublished("donor.eligibility.changed");

        byte[] body = messageConverter.toMessage(published, new MessageProperties()).getBody();

        JsonNode json = objectMapper.readTree(body);
        assertThat(fieldNames(json)).containsExactlyInAnyOrder(
                "eventId", "type", "version", "occurredAt", "source", "payload");
        JsonNode payload = json.get("payload");
        assertThat(fieldNames(payload)).containsExactlyInAnyOrder("donorId", "keycloakUsername", "bloodGroup",
                "latitude", "longitude", "eligible", "nextEligibleDate", "occurredAt");
        // Dates ISO-8601 en texte, occurredAt identique dans l'enveloppe et le payload
        assertThat(payload.get("nextEligibleDate").textValue()).isEqualTo(today.plusDays(10).toString());
        assertThat(payload.get("occurredAt").textValue()).isEqualTo(published.occurredAt().toString());
        assertThat(json.get("occurredAt").textValue()).isEqualTo(published.occurredAt().toString());

        ObjectMapper strict = objectMapper.copy().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        EventEnvelope<GeoDonorSnapshotPayload> read = strict.readValue(body, strict.getTypeFactory()
                .constructParametricType(EventEnvelope.class, GeoDonorSnapshotPayload.class));
        assertThat(read.eventId()).isEqualTo(published.eventId());
        assertThat(read.payload()).isEqualTo(new GeoDonorSnapshotPayload(donor.getId(), "donor1", BloodGroup.O_NEG,
                36.8335, 10.1815, false, today.plusDays(10), published.occurredAt()));
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
