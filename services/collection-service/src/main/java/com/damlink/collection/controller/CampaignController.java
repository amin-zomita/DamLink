package com.damlink.collection.controller;

import com.damlink.collection.dto.CampaignResponse;
import com.damlink.collection.dto.CreateCampaignRequest;
import com.damlink.collection.service.CampaignService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/campaigns")
@RequiredArgsConstructor
public class CampaignController {

    private final CampaignService campaignService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public CampaignResponse createCampaign(@Valid @RequestBody CreateCampaignRequest request) {
        return campaignService.createCampaign(request);
    }

    @GetMapping
    // Contrat : tout utilisateur authentifié, quel que soit son rôle
    @PreAuthorize("isAuthenticated()")
    public List<CampaignResponse> getAllCampaigns() {
        return campaignService.getAllCampaigns();
    }
}