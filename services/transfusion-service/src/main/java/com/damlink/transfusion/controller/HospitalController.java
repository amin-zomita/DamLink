package com.damlink.transfusion.controller;

import com.damlink.transfusion.dto.HospitalRequest;
import com.damlink.transfusion.dto.HospitalResponse;
import com.damlink.transfusion.service.HospitalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/hospitals")
@RequiredArgsConstructor
public class HospitalController {

    private final HospitalService hospitalService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public HospitalResponse createHospital(@Valid @RequestBody HospitalRequest request) {
        return hospitalService.createHospital(request);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('HOSPITAL','STOCK_MANAGER','ADMIN')")
    public HospitalResponse getHospitalById(@PathVariable Long id) {
        return hospitalService.getHospitalById(id);
    }
}