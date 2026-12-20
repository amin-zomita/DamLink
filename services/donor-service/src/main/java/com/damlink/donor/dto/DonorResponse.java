package com.damlink.donor.dto;

import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.DonorStatus;

import java.time.LocalDate;

public record DonorResponse(
        Long id,
        String fullName,
        String email,
        String cin,
        BloodGroup bloodGroup,
        String city,
        Double latitude,
        Double longitude,
        LocalDate lastDonationDate,
        LocalDate nextEligibleDate,
        DonorStatus status) {}