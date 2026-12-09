package com.damlink.lab.service;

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

    @Mock
    AnalysisRepository repository;

    @Mock
    EventPublisher events;

    @Captor
    ArgumentCaptor<EventEnvelope<?>> published;

    AnalysisService service;

    @BeforeEach
    void setUp() {
        service = new AnalysisService(repository, events);
    }

    private static ResultsRequest negativeResults() {
        return new ResultsRequest(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("14.0"), BloodGroup.O_NEG);
    }

    private Analysis pending() {
        Analysis a = new Analysis("DL-1", 1L, 1L, BloodGroup.O_NEG);
        when(repository.findById(1L)).thenReturn(Optional.of(a));
        lenient().when(repository.save(any(Analysis.class))).thenAnswer(i -> i.getArgument(0));
        return a;
    }

    @Test
    void create_newBag_isPending() {
        when(repository.existsByBagCode("DL-1")).thenReturn(false);
        when(repository.save(any(Analysis.class))).thenAnswer(i -> i.getArgument(0));

        AnalysisResponse response = service.create(new CreateAnalysisRequest("DL-1", 1L, 1L, BloodGroup.O_NEG, null));

        assertThat(response.status()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(response.results()).isNull();
    }

    @Test
    void create_duplicateBag_throws409Rule() {
        when(repository.existsByBagCode("DL-1")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateAnalysisRequest("DL-1", 1L, 1L, BloodGroup.O_NEG, null)))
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

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("RESULTS_MISSING"));
    }

    @Test
    void decide_qualified_withNegativeResults_succeeds() {
        pending();
        service.recordResults(1L, negativeResults());

        AnalysisResponse response = service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null));

        assertThat(response.status()).isEqualTo(AnalysisStatus.QUALIFIED);
        assertThat(response.decidedAt()).isNotNull();
    }

    @Test
    void decide_qualified_withPositiveTest_throwsPositiveResult() {
        pending();
        service.recordResults(1L, new ResultsRequest(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.POSITIVE, TestOutcome.NEGATIVE, new BigDecimal("14.0"), BloodGroup.O_NEG));

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("POSITIVE_RESULT"));
    }

    @Test
    void decide_rejected_keepsReason() {
        pending();
        service.recordResults(1L, negativeResults());

        AnalysisResponse response = service.decide(1L, new DecisionRequest(Decision.REJECTED, " Hémoglobine insuffisante "));

        assertThat(response.status()).isEqualTo(AnalysisStatus.REJECTED);
        assertThat(response.rejectionReason()).isEqualTo("Hémoglobine insuffisante");
    }

    @Test
    void decide_alreadyDecided_throwsAlreadyDecided() {
        pending();
        service.recordResults(1L, negativeResults());
        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null));

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.REJECTED, "trop tard")))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("ANALYSIS_ALREADY_DECIDED"));
    }

    @Test
    void recordResults_afterDecision_throwsAlreadyDecided() {
        pending();
        service.recordResults(1L, negativeResults());
        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null));

        assertThatThrownBy(() -> service.recordResults(1L, negativeResults()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("ANALYSIS_ALREADY_DECIDED"));
    }

    // ---------- événements produits ----------

    @Test
    void decide_qualified_publishesBagQualifiedWithConfirmedGroup() {
        Analysis a = pending();
        a.setCollectedAt(Instant.parse("2026-12-08T09:10:00Z"));
        service.recordResults(1L, new ResultsRequest(TestOutcome.NEGATIVE, TestOutcome.NEGATIVE, TestOutcome.NEGATIVE,
                TestOutcome.NEGATIVE, new BigDecimal("14.0"), BloodGroup.A_POS));

        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null));

        verify(events).publish(published.capture());
        assertThat(published.getValue().type()).isEqualTo("bag.qualified");
        assertThat(published.getValue().source()).isEqualTo("lab-service");
        BagQualifiedPayload payload = (BagQualifiedPayload) published.getValue().payload();
        assertThat(payload.bagCode()).isEqualTo("DL-1");
        assertThat(payload.bloodGroup()).isEqualTo(BloodGroup.A_POS);
        assertThat(payload.collectedAt()).isEqualTo(Instant.parse("2026-12-08T09:10:00Z"));
    }

    @Test
    void decide_rejected_publishesBagRejectedWithReason() {
        pending();
        service.recordResults(1L, negativeResults());

        service.decide(1L, new DecisionRequest(Decision.REJECTED, "Test VHB positif"));

        verify(events).publish(published.capture());
        assertThat(published.getValue().type()).isEqualTo("bag.rejected");
        BagRejectedPayload payload = (BagRejectedPayload) published.getValue().payload();
        assertThat(payload.reason()).isEqualTo("Test VHB positif");
        assertThat(payload.donorId()).isEqualTo(1L);
    }

    @Test
    void decide_refused_publishesNothing() {
        pending();

        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null)))
                .isInstanceOf(BusinessRuleException.class);
        verify(events, never()).publish(any());
    }

    @Test
    void decide_twice_publishesOnlyOnce() {
        pending();
        service.recordResults(1L, negativeResults());
        service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null));
        assertThatThrownBy(() -> service.decide(1L, new DecisionRequest(Decision.QUALIFIED, null)))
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
        Analysis a = new Analysis("DL-1", 1L, 1L, BloodGroup.O_NEG);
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
