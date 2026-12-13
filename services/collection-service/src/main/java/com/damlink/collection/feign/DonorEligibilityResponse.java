package com.damlink.collection.feign;

public record DonorEligibilityResponse(
        Long donorId,
        boolean eligible,
        String reason,
        String bloodGroup,
        boolean serviceAvailable
) {
    public static DonorEligibilityResponse unavailable(Long donorId) {
        return new DonorEligibilityResponse(
                donorId,
                false,
                "Service donneurs temporairement indisponible",
                null,
                false
        );
    }
}