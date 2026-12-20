package com.damlink.collection.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Client Feign vers MS1 (nom Eureka donor-service). Le jeton de l'utilisateur est relayé
 * par FeignAuthInterceptor ; le circuit breaker est celui de Spring Cloud OpenFeign.
 */
@FeignClient(name = "donor-service", fallbackFactory = DonorClientFallbackFactory.class)
public interface DonorClient {

    // Éligibilité du donneur connecté, identifié par MS1 à partir du jeton relayé
    @GetMapping("/api/v1/donors/me/eligibility")
    DonorEligibilityResponse checkMyEligibility();
}
