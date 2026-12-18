package com.damlink.lab.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

/** Analyse d'une poche prélevée. Le laboratoire ne stocke pas la poche, seulement son code. */
@Entity
@Table(name = "analysis")
public class Analysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String bagCode;

    @Column(nullable = false)
    private Long donationId;

    @Column(nullable = false)
    private Long donorId;

    /** Groupe déclaré au prélèvement. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BloodGroup declaredBloodGroup;

    /** Groupe confirmé par le laboratoire, saisi avec les résultats. */
    @Enumerated(EnumType.STRING)
    private BloodGroup confirmedBloodGroup;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AnalysisStatus status = AnalysisStatus.PENDING;

    @Column(length = 500)
    private String rejectionReason;

    /** Catégorie du motif de rejet ; null si l'analyse n'est pas rejetée ou l'a été avant le lot B7a. */
    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(20)")
    private RejectionCategory rejectionCategory;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "test_result_id")
    private TestResult testResult;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    private Instant decidedAt;

    /** Date du prélèvement, obligatoire : transmise à MS4 avec la péremption (bag.qualified). */
    @Column(nullable = false)
    private Instant collectedAt;

    /** Posé quand une réaction transfusionnelle est signalée : l'analyse est à réexaminer. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean reviewRequested = false;

    @Column(length = 500)
    private String reviewReason;

    private Instant reviewRequestedAt;

    @Version
    private Long version;

    protected Analysis() {
    }

    public Analysis(String bagCode, Long donationId, Long donorId, BloodGroup declaredBloodGroup,
                    Instant collectedAt) {
        this.bagCode = bagCode;
        this.donationId = donationId;
        this.donorId = donorId;
        this.declaredBloodGroup = declaredBloodGroup;
        this.collectedAt = collectedAt;
    }

    public boolean isDecided() {
        return status != AnalysisStatus.PENDING;
    }

    public void recordResults(TestResult results, BloodGroup confirmedBloodGroup) {
        if (this.testResult == null) {
            this.testResult = results;
        } else {
            this.testResult.update(results.getHiv(), results.getHbv(), results.getHcv(),
                    results.getSyphilis(), results.getHemoglobin());
        }
        this.confirmedBloodGroup = confirmedBloodGroup;
    }

    public void qualify() {
        this.status = AnalysisStatus.QUALIFIED;
        this.rejectionReason = null;
        this.decidedAt = Instant.now();
    }

    public void reject(String reason, RejectionCategory category) {
        this.status = AnalysisStatus.REJECTED;
        this.rejectionReason = reason;
        this.rejectionCategory = category;
        this.decidedAt = Instant.now();
    }

    public void requestReview(String reason) {
        this.reviewRequested = true;
        this.reviewReason = reason;
        this.reviewRequestedAt = Instant.now();
    }

    public Instant getCollectedAt() { return collectedAt; }
    public boolean isReviewRequested() { return reviewRequested; }
    public String getReviewReason() { return reviewReason; }
    public Instant getReviewRequestedAt() { return reviewRequestedAt; }
    public Long getId() { return id; }
    public String getBagCode() { return bagCode; }
    public Long getDonationId() { return donationId; }
    public Long getDonorId() { return donorId; }
    public BloodGroup getDeclaredBloodGroup() { return declaredBloodGroup; }
    public BloodGroup getConfirmedBloodGroup() { return confirmedBloodGroup; }
    public AnalysisStatus getStatus() { return status; }
    public String getRejectionReason() { return rejectionReason; }
    public RejectionCategory getRejectionCategory() { return rejectionCategory; }
    public TestResult getTestResult() { return testResult; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDecidedAt() { return decidedAt; }
    public Long getVersion() { return version; }
}
