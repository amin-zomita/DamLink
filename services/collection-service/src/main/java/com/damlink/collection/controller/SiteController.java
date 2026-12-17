package com.damlink.collection.controller;

import com.damlink.collection.dto.CreateSiteRequest;
import com.damlink.collection.dto.SiteResponse;
import com.damlink.collection.service.SiteService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sites")
@RequiredArgsConstructor
public class SiteController {

    private final SiteService siteService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public SiteResponse createSite(@Valid @RequestBody CreateSiteRequest request) {
        return siteService.createSite(request);
    }

    @GetMapping
    // Contrat : tout utilisateur authentifié, quel que soit son rôle
    @PreAuthorize("isAuthenticated()")
    public List<SiteResponse> getAllSites() {
        return siteService.getAllSites();
    }
}