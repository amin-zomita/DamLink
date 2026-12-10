package com.damlink.collection.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "donor-service", fallbackFactory = DonorClientFallbackFactory.class)
public interface DonorClient {

    @GetMapping("/api/v1/donors/{id}/eligibility")
    DonorEligibilityResponse checkEligibility(@PathVariable("id") Long donorId);
}