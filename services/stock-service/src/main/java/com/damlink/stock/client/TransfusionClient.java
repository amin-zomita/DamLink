package com.damlink.stock.client;

import com.damlink.stock.client.dto.HospitalDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Client Feign de MS5 transfusion-service, par nom Eureka (contrat stock-service §8, guide annexe A6).
 * Le jeton de l'utilisateur est relayé par security/FeignAuthInterceptor ; timeouts et circuit breaker
 * (celui d'OpenFeign, spring.cloud.openfeign.circuitbreaker.enabled) viennent de config-repo/application.properties.
 */
@FeignClient(name = "transfusion-service", path = "/api/v1", fallbackFactory = TransfusionClientFallbackFactory.class)
public interface TransfusionClient {

    @GetMapping("/hospitals/{id}")
    HospitalDto getHospital(@PathVariable("id") Long id);
}
