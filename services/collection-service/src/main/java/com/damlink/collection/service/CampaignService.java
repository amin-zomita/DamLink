package com.damlink.collection.service;

import com.damlink.collection.dto.CampaignResponse;
import com.damlink.collection.dto.CreateCampaignRequest;
import com.damlink.collection.entity.Campaign;
import com.damlink.collection.enums.CampaignStatus;
import com.damlink.collection.repository.CampaignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CampaignService {

    private final CampaignRepository campaignRepository;

    @Transactional
    public CampaignResponse createCampaign(CreateCampaignRequest request) {
        if (request.endDate().isBefore(request.startDate())) {
            throw new IllegalArgumentException("La date de fin doit être postérieure ou égale à la date de début");
        }

        CampaignStatus initialStatus = request.startDate().isAfter(LocalDate.now())
                ? CampaignStatus.PLANNED
                : CampaignStatus.ACTIVE;

        Campaign campaign = Campaign.builder()
                .title(request.title())
                .description(request.description())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .status(initialStatus)
                .build();

        return toResponse(campaignRepository.save(campaign));
    }

    @Transactional(readOnly = true)
    public List<CampaignResponse> getAllCampaigns() {
        return campaignRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    private CampaignResponse toResponse(Campaign campaign) {
        return new CampaignResponse(
                campaign.getId(),
                campaign.getTitle(),
                campaign.getDescription(),
                campaign.getStartDate(),
                campaign.getEndDate(),
                campaign.getStatus(),
                campaign.getCreatedAt()
        );
    }
}