package com.damlink.transfusion.controller;

import com.damlink.transfusion.dto.PatientRequest;
import com.damlink.transfusion.dto.PatientResponse;
import com.damlink.transfusion.dto.TransfusionResponse;
import com.damlink.transfusion.service.PatientService;
import com.damlink.transfusion.service.TransfusionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
public class PatientController {

    private final PatientService patientService;
    private final TransfusionService transfusionService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HOSPITAL')")
    public PatientResponse createPatient(@Valid @RequestBody PatientRequest request) {
        return patientService.createPatient(request);
    }

    @GetMapping("/{id}/transfusions")
    @PreAuthorize("hasRole('HOSPITAL')")
    public List<TransfusionResponse> getPatientTransfusions(@PathVariable Long id) {
        return transfusionService.getPatientTransfusions(id);
    }
}