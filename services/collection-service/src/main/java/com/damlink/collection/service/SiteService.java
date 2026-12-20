package com.damlink.collection.service;

import com.damlink.collection.dto.CreateSiteRequest;
import com.damlink.collection.dto.SiteResponse;
import com.damlink.collection.entity.Campaign;
import com.damlink.collection.entity.CollectionSite;
import com.damlink.collection.exception.ResourceNotFoundException;
import com.damlink.collection.repository.CampaignRepository;
import com.damlink.collection.repository.CollectionSiteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SiteService {

    private final CollectionSiteRepository siteRepository;
    private final CampaignRepository campaignRepository;

    @Transactional
    public SiteResponse createSite(CreateSiteRequest request) {
        Campaign campaign = null;
        if (request.campaignId() != null) {
            campaign = campaignRepository.findById(request.campaignId())
                    .orElseThrow(() -> new ResourceNotFoundException("Campagne introuvable : " + request.campaignId()));
        }

        CollectionSite site = CollectionSite.builder()
                .name(request.name())
                .address(request.address())
                .city(request.city())
                .latitude(request.latitude())
                .longitude(request.longitude())
                .campaign(campaign)
                .active(true)
                .build();

        return toResponse(siteRepository.save(site));
    }

    @Transactional(readOnly = true)
    public List<SiteResponse> getAllSites() {
        return siteRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    private SiteResponse toResponse(CollectionSite site) {
        return new SiteResponse(
                site.getId(),
                site.getName(),
                site.getAddress(),
                site.getCity(),
                site.getLatitude(),
                site.getLongitude(),
                site.getCampaign() != null ? site.getCampaign().getId() : null,
                site.isActive()
        );
    }
}