package com.damlink.transfusion.dto;

import com.damlink.transfusion.enums.BloodGroup;
import java.time.Instant;
import java.util.List;

public record TransfusionResponse(
        Long id,
        Long patientId,
        String patientAnonymousCode,
        BloodGroup patientBloodGroup,
        String unitCode,
        Long hospitalId,
        String nurseName,
        String notes,
        Instant transfusedAt,
        List<ReactionResponse> reactions
) {}