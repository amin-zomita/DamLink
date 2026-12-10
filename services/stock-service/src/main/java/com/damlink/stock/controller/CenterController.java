package com.damlink.stock.controller;

import com.damlink.stock.config.OpenApiConfig;
import com.damlink.stock.dto.CenterResponse;
import com.damlink.stock.service.CenterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Centres de stockage (contrat §4). */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RequestMapping("/api/v1/centers")
@Tag(name = "Centres", description = "Centres de stockage")
public class CenterController {

    private final CenterService centerService;

    public CenterController(CenterService centerService) {
        this.centerService = centerService;
    }

    @Operation(summary = "Lister les centres (tout utilisateur authentifié)")
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public List<CenterResponse> findAll() {
        return centerService.findAll();
    }
}
