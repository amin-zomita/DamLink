package com.damlink.transfusion.dto;

import java.time.Instant;

public record HospitalResponse(
        Long id,
        String name,
        String city,
        String address,
        String phone,
        Instant createdAt
) {}