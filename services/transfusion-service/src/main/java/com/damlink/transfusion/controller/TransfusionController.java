package com.damlink.transfusion.controller;

import com.damlink.transfusion.dto.*;
import com.damlink.transfusion.service.TransfusionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TransfusionController {

    private final TransfusionService transfusionService;

    @PostMapping("/transfusions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HOSPITAL')")
    public TransfusionResponse recordTransfusion(@Valid @RequestBody TransfusionRequest request) {
        return transfusionService.recordTransfusion(request);
    }

    @PostMapping("/transfusions/{id}/reactions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HOSPITAL')")
    public ReactionResponse reportReaction(@PathVariable Long id, @Valid @RequestBody ReactionRequest request) {
        return transfusionService.reportReaction(id, request);
    }

    // Sous /transfusions : le préfixe /api/v1/units/** est routé vers stock-service (MS4).
    @GetMapping("/transfusions/units/{code}/trace")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY_AGENT')")
    public UnitTraceResponse traceUnit(@PathVariable String code) {
        return transfusionService.traceUnit(code);
    }
}