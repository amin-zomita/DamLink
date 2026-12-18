package com.damlink.lab.service;

import com.damlink.lab.config.LabProperties;
import com.damlink.lab.domain.ProductType;
import com.damlink.lab.domain.RejectionCategory;
import java.time.LocalDate;
import com.damlink.lab.domain.Analysis;
import com.damlink.lab.domain.AnalysisStatus;
import com.damlink.lab.domain.BloodGroup;
import com.damlink.lab.domain.TestOutcome;
import com.damlink.lab.dto.AnalysisResponse;
import com.damlink.lab.dto.CreateAnalysisRequest;
import com.damlink.lab.dto.Decision;
import com.damlink.lab.dto.DecisionRequest;
import com.damlink.lab.dto.ResultsRequest;
import com.damlink.lab.exception.BusinessRuleException;
import com.damlink.lab.exception.ResourceNotFoundException;
import com.damlink.lab.messaging.EventPublisher;
import com.damlink.lab.messaging.event.BagQualifiedPayload;
import com.damlink.lab.messaging.event.BagRejectedPayload;
import com.damlink.lab.messaging.event.DonationCollectedPayload;
import com.damlink.lab.messaging.event.EventEnvelope;
import com.damlink.lab.messaging.event.TransfusionReactionPayload;
import com.damlink.lab.repository.AnalysisRepository;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalysisServiceTest {

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-08T09:10:00Z");

    @Mock
    AnalysisRepository repository;

    @Mock
    EventPublisher events;

    @Captor
    ArgumentCaptor<EventEnvelope<?>> published;

    AnalysisService service;

    @BeforeEach
    void setUp() {
        service = new AnalysisService(repository, events, new LabProperties(42));
    }

    private static ResultsRequest negativeResults() {
        return new ResultsRequest(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("14.0"), BloodGroup.O_NEG);
    }

    private Analysis pending() {
        Analysis a = new Analysis("DL-1", 1L, 1L, BloodGroup.O_NEG, COLLECTED_AT);
        when(repository.findById(1L)).thenReturn(Optional.of(a));
        lenient().when(repository.save(any(Analysis.class))).thenAnswer(i -> i.getArgument(0));
        return a;
    }

    @Test
    void create_newBag_isPending() {
        when(repository.existsByBagCode("DL-1")).thenReturn(false);
        when(repository.save(any(Analysis.class))).thenAnswer(i -> i.getArgument(0));

        AnalysisResponse response = service.create(new CreateAnalysisRequest("DL-1", 1L, 1L, BloodGroup.O_NEG, COLLECTED_AT));

        assertThat(response.status()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(response.results()).isNull();
    }

    @Test
    void create_duplicateBag_throws409Rule() {
        when(repository.existsByBagCode("DL-1")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateAnalysisRequest("DL-1", 1L, 1L, BloodGroup.O_NEG, COLLECTED_AT)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("BAG_ALREADY_ANALYSED"));
        verify(repository, never()).save(any());
    }

    @Test
    void get_unknownId_throwsNotFound() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(99L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void recordResults_pending_storesResultsAndConfirmedGroup() {
        pending();

        AnalysisResponse response = service.recordResults(1L, negativeResults());

        assertThat(response.results().hiv()).isEqualTo(TestOutcome.NEGATIVE);
        assertThat(response.confirmedBloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(response.status()).isEqualTo(AnalysisStatus.PENDING);
    }

    @Test
    void recordResults_twice_replacesPreviousResults() {
        pending();
        service.recordResults(1L, negativeResults());

        AnalysisResponse response = service.recordResults(1L, new ResultsRequest(TestOutcome.POSITIVE,
                TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, new BigDecimal("12.0"), BloodGroup.O_NEG));

        assertThat(response.results().hiv()).isEqualTo(TestOutcome.POSITIVE);
    }

    @Test
    void decide_withoutResults_throwsResultsMissing() {
        pending();

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("RESULTS_MISSING"));
    }

    @Test
    void decide_qualified_withNegativeResults_succeeds() {
        pending();
        service.recordResults(1L, negativeResults());

        AnalysisResponse response = service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null));

        assertThat(response.status()).isEqualTo(AnalysisStatus.QUALIFIED);
        assertThat(response.decidedAt()).isNotNull();
    }

    @Test
    void decide_qualified_withPositiveTest_throwsPositiveResult() {
        pending();
        service.recordResults(1L, new ResultsRequest(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.POSITIVE, TestOutcome.NEGATIVE, new BigDecimal("14.0"), BloodGroup.O_NEG));

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("POSITIVE_RESULT"));
    }

    @Test
    void decide_rejected_keepsReason() {
        pending();
        service.recordResults(1L, negativeResults());

        AnalysisResponse response = service.decide(1L, new DecisionRequest(Decision.REJECTED, " Hémoglobine insuffisante ", null));

        assertThat(response.status()).isEqualTo(AnalysisStatus.REJECTED);
        assertThat(response.rejectionReason()).isEqualTo("Hémoglobine insuffisante");
    }

    @Test
    void decide_alreadyDecided_throwsAlreadyDecided() {
        pending();
        service.recordResults(1L, negativeResults());
        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null));

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.REJECTED, "trop tard", null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("ANALYSIS_ALREADY_DECIDED"));
    }

    @Test
    void recordResults_afterDecision_throwsAlreadyDecided() {
        pending();
        service.recordResults(1L, negativeResults());
        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null));

        assertThatThrownBy(() -> service.recordResults(1L, negativeResults()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("ANALYSIS_ALREADY_DECIDED"));
    }

    // ---------- événements produits ----------

    @Test
    void decide_qualified_publishesBagQualifiedWithConfirmedGroup() {
        pending();
        service.recordResults(1L, new ResultsRequest(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("14.0"), BloodGroup.A_POS));

        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null));

        verify(events).publish(published.capture());
        assertThat(published.getValue().type()).isEqualTo("bag.qualified");
        assertThat(published.getValue().source()).isEqualTo("lab-service");
        BagQualifiedPayload payload = (BagQualifiedPayload) published.getValue().payload();
        assertThat(payload.bagCode()).isEqualTo("DL-1");
        assertThat(payload.bloodGroup()).isEqualTo(BloodGroup.A_POS);
        assertThat(payload.donationId()).isEqualTo(1L);
        assertThat(payload.productType()).isEqualTo(ProductType.RED_CELLS);
        assertThat(payload.collectedAt()).isEqualTo(COLLECTED_AT);
        assertThat(payload.qualifiedAt()).isAfter(COLLECTED_AT);
        assertThat(payload.expiryDate()).isEqualTo(LocalDate.of(2027, 1, 19));
        assertThat(payload.storageCenterId()).isNull();
    }

    @Test
    void decide_qualified_expiryUsesTunisDate() {
        // 23:30 UTC le 08/12 = 00:30 le 09/12 à Tunis
        Analysis a = new Analysis("DL-1", 1L, 1L, BloodGroup.O_NEG, Instant.parse("2026-12-08T23:30:00Z"));
        when(repository.findById(1L)).thenReturn(Optional.of(a));
        when(repository.save(any(Analysis.class))).thenAnswer(i -> i.getArgument(0));
        service.recordResults(1L, negativeResults());

        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null));

        verify(events).publish(published.capture());
        assertThat(((BagQualifiedPayload) published.getValue().payload()).expiryDate())
                .isEqualTo(LocalDate.of(2027, 1, 20));
    }

    @Test
    void decide_withoutCollectedAt_refusesQualificationButAllowsRejection() {
        Analysis old = new Analysis("DL-1", 1L, 1L, BloodGroup.O_NEG, null);
        when(repository.findById(1L)).thenReturn(Optional.of(old));
        when(repository.save(any(Analysis.class))).thenAnswer(i -> i.getArgument(0));
        service.recordResults(1L, negativeResults());

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("COLLECTED_AT_MISSING"));
        assertThat(old.getStatus()).isEqualTo(AnalysisStatus.PENDING);
        verify(events, never()).publish(any());

        assertThat(service.decide(1L, new DecisionRequest(Decision.REJECTED, "date inconnue", null)).status())
                .isEqualTo(AnalysisStatus.REJECTED);
    }

    @Test
    void decide_rejected_publishesBagRejectedWithReason() {
        pending();
        service.recordResults(1L, negativeResults());

        service.decide(1L, new DecisionRequest(Decision.REJECTED, "Test VHB positif", null));

        verify(events).publish(published.capture());
        assertThat(published.getValue().type()).isEqualTo("bag.rejected");
        BagRejectedPayload payload = (BagRejectedPayload) published.getValue().payload();
        assertThat(payload.reason()).isEqualTo("Test VHB positif");
        assertThat(payload.donorId()).isEqualTo(1L);
        // Catégorie non précisée : MEDICAL, par prudence
        assertThat(payload.reasonCategory()).isEqualTo(RejectionCategory.MEDICAL);
    }

    @Test
    void decide_rejectedForTechnicalReason_publishesTechnicalCategory() {
        pending();
        service.recordResults(1L, negativeResults());

        AnalysisResponse response = service.decide(1L,
                new DecisionRequest(Decision.REJECTED, "Poche percée", RejectionCategory.TECHNICAL));

        assertThat(response.rejectionCategory()).isEqualTo(RejectionCategory.TECHNICAL);
        verify(events).publish(published.capture());
        assertThat(((BagRejectedPayload) published.getValue().payload()).reasonCategory())
                .isEqualTo(RejectionCategory.TECHNICAL);
    }

    @Test
    void decide_technicalRejectionWithPositiveTest_isRefused() {
        Analysis analysis = pending();
        service.recordResults(1L, new ResultsRequest(TestOutcome.NEGATIVE, TestOutcome.POSITIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("14.0"), BloodGroup.O_NEG));

        assertThatThrownBy(() -> service.decide(1L,
                new DecisionRequest(Decision.REJECTED, "Poche percée", RejectionCategory.TECHNICAL)))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("MEDICAL_REASON_REQUIRED");
        assertThat(analysis.getStatus()).isEqualTo(AnalysisStatus.PENDING);
        verify(events, never()).publish(any());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void createFromEvent_withKnownBagCode_logsWarnAndCreatesNothing(CapturedOutput output) {
        when(repository.existsByBagCode("DL-2026-001000")).thenReturn(true);

        service.createFromEvent(new DonationCollectedPayload(42L, "DL-2026-001000", 7L, BloodGroup.O_NEG, COLLECTED_AT));

        verify(repository, never()).save(any());
        assertThat(output.getOut()).contains("WARN").contains("DL-2026-001000");
    }

    @Test
    void decide_refused_publishesNothing() {
        pending();

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null)))
                .isInstanceOf(BusinessRuleException.class);
        verify(events, never()).publish(any());
    }

    @Test
    void decide_twice_publishesOnlyOnce() {
        pending();
        service.recordResults(1L, negativeResults());
        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null));
        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null, null)))
                .isInstanceOf(BusinessRuleException.class);

        verify(events, times(1)).publish(any());
    }

    // ---------- événements consommés ----------

    @Test
    void createFromEvent_newBag_createsPendingAnalysis() {
        when(repository.existsByBagCode("DL-9")).thenReturn(false);

        service.createFromEvent(new DonationCollectedPayload(9L, "DL-9", 3L, BloodGroup.B_NEG, Instant.now()));

        ArgumentCaptor<Analysis> saved = ArgumentCaptor.forClass(Analysis.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(saved.getValue().getDeclaredBloodGroup()).isEqualTo(BloodGroup.B_NEG);
        assertThat(saved.getValue().getCollectedAt()).isNotNull();
    }

    @Test
    void createFromEvent_existingBag_isIgnored() {
        when(repository.existsByBagCode("DL-9")).thenReturn(true);

        service.createFromEvent(new DonationCollectedPayload(9L, "DL-9", 3L, BloodGroup.B_NEG, Instant.now()));

        verify(repository, never()).save(any());
    }

    @Test
    void requestReview_knownBag_marksAnalysisWithoutChangingDecision() {
        Analysis a = new Analysis("DL-1", 1L, 1L, BloodGroup.O_NEG, COLLECTED_AT);
        a.recordResults(new com.damlink.lab.domain.TestResult(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, new BigDecimal("14.0")), BloodGroup.O_NEG);
        a.qualify();
        when(repository.findByBagCode("DL-1")).thenReturn(Optional.of(a));

        service.requestReview(new TransfusionReactionPayload(12L, "DL-1", "FEVER", "SEVERE", Instant.now()));

        assertThat(a.isReviewRequested()).isTrue();
        assertThat(a.getReviewReason()).contains("SEVERE");
        assertThat(a.getStatus()).isEqualTo(AnalysisStatus.QUALIFIED);
    }

    @Test
    void requestReview_unknownBag_isIgnoredWithoutError() {
        when(repository.findByBagCode("DL-X")).thenReturn(Optional.empty());

        service.requestReview(new TransfusionReactionPayload(12L, "DL-X", null, null, null));

        verify(repository, never()).save(any());
    }
}
