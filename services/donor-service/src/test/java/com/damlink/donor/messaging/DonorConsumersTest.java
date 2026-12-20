package com.damlink.donor.messaging;

import com.damlink.donor.config.BusinessDates;
import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Deferral;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.domain.DonorStatus;
import com.damlink.donor.messaging.consumer.BagRejectedConsumer;
import com.damlink.donor.messaging.consumer.DonationCollectedConsumer;
import com.damlink.donor.messaging.event.BagRejectedPayload;
import com.damlink.donor.messaging.event.DonationCollectedPayload;
import com.damlink.donor.messaging.event.DonorSnapshotPayload;
import com.damlink.donor.messaging.event.EventEnvelope;
import com.damlink.donor.support.DonorTestSupport;
import com.damlink.donor.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Événements consommés (contrat §4.2), consommateurs appelés directement (guide §13.1). */
@ServiceIntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class DonorConsumersTest extends DonorTestSupport {

    private static final String BAG = "DL-2026-001000";
    private static final Instant AT = Instant.parse("2026-12-08T09:10:00Z");

    @Autowired
    private DonationCollectedConsumer donationConsumer;
    @Autowired
    private BagRejectedConsumer rejectionConsumer;
    @Autowired
    private Jackson2JsonMessageConverter messageConverter;

    private static EventEnvelope<DonationCollectedPayload> donation(Long donorId, BloodGroup group, Instant at) {
        return donationEnvelope(new DonationCollectedPayload(42L, BAG, donorId, group, at));
    }

    private static EventEnvelope<DonationCollectedPayload> donationEnvelope(DonationCollectedPayload payload) {
        return new EventEnvelope<>(UUID.randomUUID(), "donation.collected", 1, AT, "collection-service", payload);
    }

    private static EventEnvelope<BagRejectedPayload> rejection(Long donorId, String reason, Instant at) {
        return rejectionEnvelope(new BagRejectedPayload(12L, BAG, 5L, donorId, reason, "MEDICAL", at));
    }

    private static EventEnvelope<BagRejectedPayload> rejectionEnvelope(BagRejectedPayload payload) {
        return new EventEnvelope<>(UUID.randomUUID(), "bag.rejected", 1, AT, "lab-service", payload);
    }

    private static Instant noon(LocalDate date) {
        return date.atTime(12, 0).atZone(BusinessDates.ZONE).toInstant();
    }

    private Donor savedDonor() {
        return donorRepository.save(newDonor("donor1"));
    }

    // --- donation.collected ---

    @Test
    void donation_twiceWithSameEventId_hasOneEffectAndOnePublication() {
        Donor donor = savedDonor();
        LocalDate today = BusinessDates.today();
        var event = donation(donor.getId(), BloodGroup.O_NEG, noon(today));

        donationConsumer.onDonationCollected(event);
        donationConsumer.onDonationCollected(event);

        DonorSnapshotPayload payload = onlySnapshot("donor.eligibility.changed");
        assertThat(payload.eligible()).isFalse();
        assertThat(payload.nextEligibleDate()).isEqualTo(today.plusDays(56));
        Donor stored = reload(donor);
        assertThat(stored.getLastDonationDate()).isEqualTo(today);
        assertThat(stored.getNextEligibleDate()).isEqualTo(today.plusDays(56));
        assertThat(stored.getStatus()).isEqualTo(DonorStatus.NOT_ELIGIBLE);
        assertThat(processedEventRepository.findAll()).singleElement().satisfies(p -> {
            assertThat(p.getEventId()).isEqualTo(event.eventId());
            assertThat(p.getType()).isEqualTo("donation.collected");
        });
    }

    // 23 h 30 UTC = 0 h 30 le lendemain à Tunis
    @Test
    void donation_usesTunisDate() {
        Donor donor = savedDonor();

        donationConsumer.onDonationCollected(
                donation(donor.getId(), BloodGroup.O_NEG, Instant.parse("2026-12-08T23:30:00Z")));

        assertThat(reload(donor).getLastDonationDate()).isEqualTo(LocalDate.of(2026, 12, 9));
        assertThat(reload(donor).getNextEligibleDate()).isEqualTo(LocalDate.of(2027, 2, 3));
    }

    @Test
    void donation_olderThanLastOne_neverMovesDatesBack() {
        LocalDate today = BusinessDates.today();
        Donor donor = savedDonor();
        donationConsumer.onDonationCollected(donation(donor.getId(), BloodGroup.O_NEG, noon(today)));

        var late = donation(donor.getId(), BloodGroup.O_NEG, noon(today.minusDays(100)));
        donationConsumer.onDonationCollected(late);

        Donor stored = reload(donor);
        assertThat(stored.getLastDonationDate()).isEqualTo(today);
        assertThat(stored.getNextEligibleDate()).isEqualTo(today.plusDays(56));
        assertThat(processedEventRepository.existsById(late.eventId())).isTrue();
        onlySnapshot("donor.eligibility.changed"); // le premier don seulement
    }

    @Test
    void donation_withOtherOrMissingBloodGroup_keepsProfileGroup() {
        Donor donor = savedDonor();

        donationConsumer.onDonationCollected(donation(donor.getId(), BloodGroup.AB_POS, AT));
        donationConsumer.onDonationCollected(donation(donor.getId(), null, AT));

        assertThat(reload(donor).getBloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(processedEventRepository.count()).isEqualTo(2);
    }

    @Test
    void donation_ofUnknownDonor_isAcknowledged() {
        var event = donation(999_999L, BloodGroup.O_NEG, AT);

        donationConsumer.onDonationCollected(event);

        assertThat(processedEventRepository.existsById(event.eventId())).isTrue();
        nothingPublished();
    }

    @ParameterizedTest
    @ValueSource(strings = {"donorId", "bagCode", "collectedAt", "payload"})
    void donation_withoutRequiredField_isRejected(String missing) {
        Donor donor = savedDonor();
        var event = donationEnvelope("payload".equals(missing) ? null : new DonationCollectedPayload(42L,
                "bagCode".equals(missing) ? null : BAG,
                "donorId".equals(missing) ? null : donor.getId(),
                BloodGroup.O_NEG,
                "collectedAt".equals(missing) ? null : AT));

        assertThatThrownBy(() -> donationConsumer.onDonationCollected(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class).hasMessageContaining(missing);

        assertThat(processedEventRepository.existsById(event.eventId())).isFalse();
        assertThat(reload(donor).getLastDonationDate()).isNull();
        nothingPublished();
    }

    // --- bag.rejected ---

    @Test
    void rejection_twiceWithSameEventId_createsOneDeferralAndOnePublication() {
        Donor donor = savedDonor();
        LocalDate today = BusinessDates.today();
        var event = rejection(donor.getId(), "Test VHB positif", noon(today));

        rejectionConsumer.onBagRejected(event);
        rejectionConsumer.onBagRejected(event);

        assertThat(deferralRepository.findByDonorId(donor.getId())).singleElement().satisfies(d -> {
            assertThat(d.isPermanent()).isFalse();
            assertThat(d.getReason()).isEqualTo("Poche " + BAG + " rejetée : Test VHB positif");
            assertThat(d.getStartDate()).isEqualTo(today);
            assertThat(d.getEndDate()).isEqualTo(today.plusDays(179));
        });
        DonorSnapshotPayload payload = onlySnapshot("donor.eligibility.changed");
        assertThat(payload.eligible()).isFalse();
        assertThat(payload.nextEligibleDate()).isEqualTo(today.plusDays(180));
        assertThat(reload(donor).getStatus()).isEqualTo(DonorStatus.DEFERRED);
        assertThat(processedEventRepository.count()).isEqualTo(1);
    }

    // Motif technique : événement traité, donneur inchangé, rien de publié
    @Test
    void rejection_technical_doesNotDeferDonor() {
        Donor donor = savedDonor();
        var event = rejectionEnvelope(new BagRejectedPayload(12L, BAG, 5L, donor.getId(), "Poche percée",
                "TECHNICAL", noon(BusinessDates.today())));

        rejectionConsumer.onBagRejected(event);

        assertThat(deferralRepository.count()).isZero();
        assertThat(reload(donor).getStatus()).isEqualTo(DonorStatus.ELIGIBLE);
        assertThat(processedEventRepository.existsById(event.eventId())).isTrue();
        nothingPublished();
    }

    // Ancien producteur ou valeur inconnue : ajournement par prudence, avec un WARN
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"AUTRE"})
    void rejection_withoutKnownCategory_isTreatedAsMedical(String category, CapturedOutput output) {
        Donor donor = savedDonor();
        LocalDate today = BusinessDates.today();

        rejectionConsumer.onBagRejected(rejectionEnvelope(new BagRejectedPayload(12L, BAG, 5L, donor.getId(),
                "Test VHB positif", category, noon(today))));

        assertThat(deferralRepository.findByDonorId(donor.getId())).singleElement()
                .satisfies(d -> assertThat(d.getEndDate()).isEqualTo(today.plusDays(179)));
        assertThat(onlySnapshot("donor.eligibility.changed").eligible()).isFalse();
        assertThat(output.getOut()).contains("WARN").contains("reasonCategory absente ou inconnue");
    }

    @Test
    void rejection_ofInactiveDonor_keepsInactiveStatus() {
        Donor donor = newDonor("donor1");
        donor.setStatus(DonorStatus.INACTIVE);
        donor.setPublishedEligible(false);
        donorRepository.save(donor);

        rejectionConsumer.onBagRejected(rejection(donor.getId(), "Test VHB positif", noon(BusinessDates.today())));

        assertThat(deferralRepository.findByDonorId(donor.getId())).hasSize(1);
        assertThat(reload(donor).getStatus()).isEqualTo(DonorStatus.INACTIVE);
        nothingPublished();
    }

    @Test
    void rejection_withLongReason_isTruncated() {
        Donor donor = savedDonor();

        rejectionConsumer.onBagRejected(rejection(donor.getId(), "x".repeat(500), AT));

        assertThat(deferralRepository.findByDonorId(donor.getId())).singleElement()
                .extracting(Deferral::getReason).asString().hasSize(255).startsWith("Poche " + BAG);
    }

    @Test
    void rejection_ofUnknownDonor_isAcknowledged() {
        var event = rejection(999_999L, "Test VHB positif", AT);

        rejectionConsumer.onBagRejected(event);

        assertThat(processedEventRepository.existsById(event.eventId())).isTrue();
        assertThat(deferralRepository.count()).isZero();
        nothingPublished();
    }

    @ParameterizedTest
    @ValueSource(strings = {"donorId", "bagCode", "reason", "rejectedAt", "payload"})
    void rejection_withoutRequiredField_isRejected(String missing) {
        Donor donor = savedDonor();
        var event = rejectionEnvelope("payload".equals(missing) ? null : new BagRejectedPayload(12L,
                "bagCode".equals(missing) ? null : BAG, 5L,
                "donorId".equals(missing) ? null : donor.getId(),
                "reason".equals(missing) ? null : "Test VHB positif", "MEDICAL",
                "rejectedAt".equals(missing) ? null : AT));

        assertThatThrownBy(() -> rejectionConsumer.onBagRejected(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class).hasMessageContaining(missing);

        assertThat(processedEventRepository.existsById(event.eventId())).isFalse();
        assertThat(deferralRepository.count()).isZero();
        nothingPublished();
    }

    @Test
    void messages_withoutEventId_areRejected() {
        Donor donor = savedDonor();
        var donation = new EventEnvelope<>(null, "donation.collected", 1, AT, "collection-service",
                new DonationCollectedPayload(42L, BAG, donor.getId(), BloodGroup.O_NEG, AT));
        var rejection = new EventEnvelope<>(null, "bag.rejected", 1, AT, "lab-service",
                new BagRejectedPayload(12L, BAG, 5L, donor.getId(), "motif", "MEDICAL", AT));

        assertThatThrownBy(() -> donationConsumer.onDonationCollected(donation))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class).hasMessageContaining("eventId");
        assertThatThrownBy(() -> rejectionConsumer.onBagRejected(rejection))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class).hasMessageContaining("eventId");
        assertThat(processedEventRepository.count()).isZero();
        nothingPublished();
    }

    // --- messages réels de MS2 et MS3 ---

    /** Type déduit de la signature du listener, sans en-tête __TypeId__. */
    private EventEnvelope<?> receive(Class<?> consumer, String method, String json) throws Exception {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setInferredArgumentType(
                consumer.getMethod(method, EventEnvelope.class).getGenericParameterTypes()[0]);
        return (EventEnvelope<?>) messageConverter.fromMessage(
                new Message(json.getBytes(StandardCharsets.UTF_8), properties));
    }

    @Test
    void messageOfCollectionService_isDeserialized() throws Exception {
        EventEnvelope<?> event = receive(DonationCollectedConsumer.class, "onDonationCollected", """
                {"eventId":"8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11","type":"donation.collected","version":1,
                 "occurredAt":"2026-12-08T09:15:00Z","source":"collection-service",
                 "payload":{"donationId":42,"bagCode":"DL-2026-000042","donorId":7,"bloodGroup":"O_NEG",
                            "collectedAt":"2026-12-08T09:10:00.123456Z"}}
                """);

        assertThat(event.eventId()).isEqualTo(UUID.fromString("8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11"));
        assertThat(event.payload()).isEqualTo(new DonationCollectedPayload(42L, "DL-2026-000042", 7L,
                BloodGroup.O_NEG, Instant.parse("2026-12-08T09:10:00.123456Z")));
    }

    @Test
    void messageOfLabService_isDeserialized() throws Exception {
        EventEnvelope<?> event = receive(BagRejectedConsumer.class, "onBagRejected", """
                {"eventId":"3d6f1c52-7b8e-4f0a-a2c4-91e5d7b0c3aa","type":"bag.rejected","version":1,
                 "occurredAt":"2026-12-14T11:00:00Z","source":"lab-service",
                 "payload":{"analysisId":12,"bagCode":"DL-2026-001000","donationId":5,"donorId":1,
                            "reason":"Test VHB positif","reasonCategory":"MEDICAL","rejectedAt":"2026-12-14T11:00:00Z"}}
                """);

        assertThat(event.payload()).isEqualTo(new BagRejectedPayload(12L, "DL-2026-001000", 5L, 1L,
                "Test VHB positif", "MEDICAL", Instant.parse("2026-12-14T11:00:00Z")));
    }
}
