package com.damlink.collection.controller;

import com.damlink.collection.dto.CreateSlotRequest;
import com.damlink.collection.dto.SlotResponse;
import com.damlink.collection.service.SlotService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class SlotController {

    private final SlotService slotService;

    @PostMapping("/api/v1/slots")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('COLLECTION_AGENT', 'ADMIN')")
    public SlotResponse createSlot(@Valid @RequestBody CreateSlotRequest request) {
        return slotService.createSlot(request);
    }

    @GetMapping("/api/v1/sites/{id}/slots")
    // Contrat : tout utilisateur authentifié, quel que soit son rôle
    @PreAuthorize("isAuthenticated()")
    public List<SlotResponse> getSlotsBySiteAndDate(
            @PathVariable("id") Long siteId,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return slotService.getSlotsBySiteAndDate(siteId, date);
    }
}