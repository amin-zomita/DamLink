package com.damlink.template.controller;

import com.damlink.template.dto.CreateSampleRequest;
import com.damlink.template.dto.SampleResponse;
import com.damlink.template.service.SampleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/** CRUD d'exemple : HTTP seulement, aucune règle métier (guide §5.2). */
@RestController
@RequestMapping("/api/v1/template/samples")
@Tag(name = "Samples", description = "Domaine d'exemple du modèle")
public class SampleController {

    private final SampleService sampleService;

    public SampleController(SampleService sampleService) {
        this.sampleService = sampleService;
    }

    @Operation(summary = "Lister les samples")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste"),
            @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide"),
            @ApiResponse(responseCode = "403", description = "Rôle ADMIN requis")})
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public List<SampleResponse> findAll() {
        return sampleService.findAll();
    }

    @Operation(summary = "Lire un sample")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Trouvé"),
            @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide"),
            @ApiResponse(responseCode = "403", description = "Rôle ADMIN requis"),
            @ApiResponse(responseCode = "404", description = "Inexistant (code NOT_FOUND)")})
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{id}")
    public SampleResponse findById(@PathVariable Long id) {
        return sampleService.findById(id);
    }

    @Operation(summary = "Créer un sample (publie template.sample.created)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Créé, en-tête Location"),
            @ApiResponse(responseCode = "400", description = "Entrée invalide (VALIDATION_ERROR, MALFORMED_JSON)"),
            @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide"),
            @ApiResponse(responseCode = "403", description = "Rôle ADMIN requis")})
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<SampleResponse> create(@Valid @RequestBody CreateSampleRequest request) {
        SampleResponse created = sampleService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/template/samples/" + created.id())).body(created);
    }
}
