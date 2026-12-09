package com.damlink.transfusion.dto;

import jakarta.validation.constraints.NotBlank;

public record HospitalRequest(
        @NotBlank String name,
        @NotBlank String city,
        @NotBlank String address,
        @NotBlank String phone
) {}