package com.damlink.donor.dto;

import com.damlink.donor.domain.BloodGroup;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateDonorRequest(
        @NotBlank String fullName,
        @NotBlank @Email String email,
        @NotBlank String cin,
        @NotNull BloodGroup bloodGroup,
        @NotBlank String city,
        Double latitude,
        Double longitude) {}