package com.damlink.collection.service;

import com.damlink.collection.dto.CreateSlotRequest;
import com.damlink.collection.dto.SlotResponse;
import com.damlink.collection.entity.Campaign;
import com.damlink.collection.entity.CollectionSite;
import com.damlink.collection.entity.Slot;
import com.damlink.collection.exception.ResourceNotFoundException;
import com.damlink.collection.repository.CampaignRepository;
import com.damlink.collection.repository.CollectionSiteRepository;
import com.damlink.collection.repository.SlotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SlotService {

    private final SlotRepository slotRepository;
    private final CollectionSiteRepository siteRepository;
    private final CampaignRepository campaignRepository;

    @Transactional
    public SlotResponse createSlot(CreateSlotRequest request) {
        if (!request.endTime().isAfter(request.startTime())) {
            throw new IllegalArgumentException("L'heure de fin doit être postérieure à l'heure de début");
        }

        CollectionSite site = siteRepository.findById(request.siteId())
                .orElseThrow(() -> new ResourceNotFoundException("Site de collecte introuvable : " + request.siteId()));

        Campaign campaign = site.getCampaign();
        if (request.campaignId() != null) {
            campaign = campaignRepository.findById(request.campaignId())
                    .orElseThrow(() -> new ResourceNotFoundException("Campagne introuvable : " + request.campaignId()));
        }

        Slot slot = Slot.builder()
                .site(site)
                .campaign(campaign)
                .slotDate(request.slotDate())
                .startTime(request.startTime())
                .endTime(request.endTime())
                .capacity(request.capacity())
                .bookedCount(0)
                .build();

        return toResponse(slotRepository.save(slot));
    }

    @Transactional(readOnly = true)
    public List<SlotResponse> getSlotsBySiteAndDate(Long siteId, LocalDate date) {
        if (!siteRepository.existsById(siteId)) {
            throw new ResourceNotFoundException("Site de collecte introuvable : " + siteId);
        }

        return slotRepository.findBySiteIdAndSlotDateOrderByStartTimeAsc(siteId, date).stream()
                .map(this::toResponse)
                .toList();
    }

    private SlotResponse toResponse(Slot slot) {
        int remaining = Math.max(0, slot.getCapacity() - slot.getBookedCount());
        return new SlotResponse(
                slot.getId(),
                slot.getSite().getId(),
                slot.getSite().getName(),
                slot.getCampaign() != null ? slot.getCampaign().getId() : null,
                slot.getSlotDate(),
                slot.getStartTime(),
                slot.getEndTime(),
                slot.getCapacity(),
                slot.getBookedCount(),
                remaining
        );
    }
}