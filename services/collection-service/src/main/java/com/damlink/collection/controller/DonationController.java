package com.damlink.collection.controller;

import com.damlink.collection.dto.CreateDonationRequest;
import com.damlink.collection.dto.DonationResponse;
import com.damlink.collection.service.DonationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/donations")
@RequiredArgsConstructor
public class DonationController {

    private final DonationService donationService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('COLLECTION_AGENT')")
    public DonationResponse recordDonation(@Valid @RequestBody CreateDonationRequest request) {
        return donationService.recordDonation(request);
    }
}