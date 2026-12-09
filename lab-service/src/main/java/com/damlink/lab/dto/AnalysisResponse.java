package com.damlink.lab.dto;

import com.damlink.lab.domain.AnalysisStatus;
import com.damlink.lab.domain.BloodGroup;

import java.time.Instant;

public record AnalysisResponse(Long id, String bagCode, Long donationId, Long donorId,
                               BloodGroup declaredBloodGroup, BloodGroup confirmedBloodGroup,
                               AnalysisStatus status, String rejectionReason,
                               TestResultResponse results, Instant collectedAt,
                               boolean reviewRequested, String reviewReason,
                               Instant createdAt, Instant decidedAt) {
}
