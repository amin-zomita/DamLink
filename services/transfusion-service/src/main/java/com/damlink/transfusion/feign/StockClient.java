package com.damlink.transfusion.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Client Feign vers stock-service (nom Eureka). Un seul circuit breaker : celui d'OpenFeign
 * (spring.cloud.openfeign.circuitbreaker.enabled=true), avec repli dans {@link StockClientFallbackFactory}.
 * Le jeton de l'utilisateur est relaye par {@link FeignAuthInterceptor}.
 */
@FeignClient(name = "stock-service", path = "/api/v1", fallbackFactory = StockClientFallbackFactory.class)
public interface StockClient {

    @GetMapping("/units/{code}")
    StockUnitResponse getUnitByCode(@PathVariable("code") String code);
}
