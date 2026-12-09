package com.damlink.transfusion.feign;

import com.damlink.transfusion.dto.StockUnitResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "stock-service", path = "/api/v1")
public interface StockClient {

    @GetMapping("/units/{code}")
    StockUnitResponse getUnitByCode(@PathVariable("code") String code);
}