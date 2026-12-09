package com.damlink.lab.dto;

import com.damlink.lab.domain.TestOutcome;

import java.math.BigDecimal;
import java.time.Instant;

public record TestResultResponse(TestOutcome hiv, TestOutcome hbv, TestOutcome hcv, TestOutcome syphilis,
                                 BigDecimal hemoglobin, Instant enteredAt) {
}
