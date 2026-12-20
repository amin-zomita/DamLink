package com.damlink.lab.mapper;

import com.damlink.lab.domain.Analysis;
import com.damlink.lab.domain.TestResult;
import com.damlink.lab.dto.AnalysisResponse;
import com.damlink.lab.dto.TestResultResponse;

public final class AnalysisMapper {

    private AnalysisMapper() {
    }

    public static AnalysisResponse toResponse(Analysis a) {
        return new AnalysisResponse(a.getId(), a.getBagCode(), a.getDonationId(), a.getDonorId(),
                a.getDeclaredBloodGroup(), a.getConfirmedBloodGroup(), a.getStatus(), a.getRejectionReason(),
                a.getRejectionCategory(),
                toResponse(a.getTestResult()), a.getCollectedAt(), a.isReviewRequested(), a.getReviewReason(),
                a.getCreatedAt(), a.getDecidedAt());
    }

    private static TestResultResponse toResponse(TestResult r) {
        if (r == null) {
            return null;
        }
        return new TestResultResponse(r.getHiv(), r.getHbv(), r.getHcv(), r.getSyphilis(),
                r.getHemoglobin(), r.getEnteredAt());
    }
}
