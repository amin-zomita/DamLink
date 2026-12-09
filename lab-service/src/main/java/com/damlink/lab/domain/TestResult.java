package com.damlink.lab.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/** Résultats des tests sérologiques et de l'hémoglobine d'une poche. */
@Entity
@Table(name = "test_result")
public class TestResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TestOutcome hiv;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TestOutcome hbv;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TestOutcome hcv;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TestOutcome syphilis;

    /** Hémoglobine en g/dL. */
    @Column(nullable = false, precision = 4, scale = 1)
    private BigDecimal hemoglobin;

    @Column(nullable = false)
    private Instant enteredAt;

    protected TestResult() {
    }

    public TestResult(TestOutcome hiv, TestOutcome hbv, TestOutcome hcv, TestOutcome syphilis, BigDecimal hemoglobin) {
        update(hiv, hbv, hcv, syphilis, hemoglobin);
    }

    public void update(TestOutcome hiv, TestOutcome hbv, TestOutcome hcv, TestOutcome syphilis, BigDecimal hemoglobin) {
        this.hiv = hiv;
        this.hbv = hbv;
        this.hcv = hcv;
        this.syphilis = syphilis;
        this.hemoglobin = hemoglobin;
        this.enteredAt = Instant.now();
    }

    public boolean hasPositiveTest() {
        return hiv == TestOutcome.POSITIVE || hbv == TestOutcome.POSITIVE
                || hcv == TestOutcome.POSITIVE || syphilis == TestOutcome.POSITIVE;
    }

    public Long getId() { return id; }
    public TestOutcome getHiv() { return hiv; }
    public TestOutcome getHbv() { return hbv; }
    public TestOutcome getHcv() { return hcv; }
    public TestOutcome getSyphilis() { return syphilis; }
    public BigDecimal getHemoglobin() { return hemoglobin; }
    public Instant getEnteredAt() { return enteredAt; }
}
