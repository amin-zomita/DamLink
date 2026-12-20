package com.damlink.lab.controller;

import com.damlink.lab.domain.AnalysisStatus;
import com.damlink.lab.dto.AnalysisResponse;
import com.damlink.lab.dto.CreateAnalysisRequest;
import com.damlink.lab.dto.DecisionRequest;
import com.damlink.lab.dto.ResultsRequest;
import com.damlink.lab.service.AnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/analyses")
public class AnalysisController {

    private final AnalysisService service;

    public AnalysisController(AnalysisService service) {
        this.service = service;
    }

    @Operation(summary = "Liste des analyses, filtrable par statut")
    @ApiResponse(responseCode = "200", description = "Page d'analyses")
    @PreAuthorize("hasRole('LAB_TECHNICIAN')")
    @GetMapping
    public Page<AnalysisResponse> list(@RequestParam(required = false) AnalysisStatus status,
                                       @ParameterObject @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return service.list(status, pageable);
    }

    @Operation(summary = "Détail d'une analyse")
    @ApiResponse(responseCode = "200", description = "Analyse trouvée")
    @ApiResponse(responseCode = "404", description = "Analyse inexistante")
    @PreAuthorize("hasRole('LAB_TECHNICIAN')")
    @GetMapping("/{id}")
    public AnalysisResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @Operation(summary = "Création manuelle d'une analyse (normalement créée par l'événement donation.collected)")
    @ApiResponse(responseCode = "201", description = "Analyse créée")
    @ApiResponse(responseCode = "400", description = "Entrée invalide")
    @ApiResponse(responseCode = "409", description = "Une analyse existe déjà pour cette poche")
    @PreAuthorize("hasAnyRole('LAB_TECHNICIAN','ADMIN')")
    @PostMapping
    public ResponseEntity<AnalysisResponse> create(@Valid @RequestBody CreateAnalysisRequest request) {
        AnalysisResponse created = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/analyses/" + created.id())).body(created);
    }

    @Operation(summary = "Saisie ou correction des résultats d'une analyse non décidée")
    @ApiResponse(responseCode = "200", description = "Résultats enregistrés")
    @ApiResponse(responseCode = "400", description = "Entrée invalide")
    @ApiResponse(responseCode = "404", description = "Analyse inexistante")
    @ApiResponse(responseCode = "409", description = "Analyse déjà décidée")
    @PreAuthorize("hasRole('LAB_TECHNICIAN')")
    @PutMapping("/{id}/results")
    public AnalysisResponse recordResults(@PathVariable Long id, @Valid @RequestBody ResultsRequest request) {
        return service.recordResults(id, request);
    }

    @Operation(summary = "Décision : poche qualifiée ou rejetée (avec motif)")
    @ApiResponse(responseCode = "200", description = "Décision enregistrée")
    @ApiResponse(responseCode = "400", description = "Entrée invalide (motif manquant pour un rejet)")
    @ApiResponse(responseCode = "404", description = "Analyse inexistante")
    @ApiResponse(responseCode = "409", description = "Résultats manquants, test positif, catégorie de rejet incohérente ou analyse déjà décidée")
    @PreAuthorize("hasRole('LAB_TECHNICIAN')")
    @PatchMapping("/{id}/decision")
    public AnalysisResponse decide(@PathVariable Long id, @Valid @RequestBody DecisionRequest request) {
        return service.decide(id, request);
    }
}
