package com.damlink.collection.feign;

import com.damlink.collection.exception.UpstreamAuthException;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class DonorClientFallbackFactory implements FallbackFactory<DonorClient> {

    @Override
    public DonorClient create(Throwable cause) {
        return donorId -> {
            if (cause instanceof FeignException fe && (fe.status() == 401 || fe.status() == 403)) {
                throw new UpstreamAuthException(fe.status(), "Authentification rejetée par donor-service");
            }
            log.warn("Fallback Resilience4j déclenché pour donor-service (donorId={}): {}", donorId, cause.getMessage());
            return DonorEligibilityResponse.unavailable(donorId);
        };
    }
}