package com.damlink.donor.dto;

import com.damlink.donor.domain.BloodGroup;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateDonorRequest(
        @NotBlank String fullName,
        @NotBlank @Email String email,
        @NotBlank String cin,
        @NotNull BloodGroup bloodGroup,
        @NotBlank String city,
        @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
        @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude) {}