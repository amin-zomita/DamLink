package com.damlink.transfusion.dto;

import com.damlink.transfusion.enums.BloodGroup;
import java.time.Instant;
import java.util.List;

public record UnitTraceResponse(
        String unitCode,
        Long transfusionId,
        Instant transfusedAt,
        String nurseName,
        String notes,
        HospitalResponse hospital,
        String patientAnonymousCode,
        BloodGroup patientBloodGroup,
        List<ReactionResponse> reactions
) {}