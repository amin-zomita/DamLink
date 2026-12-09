package com.damlink.transfusion.dto;

import com.damlink.transfusion.enums.ReactionSeverity;
import com.damlink.transfusion.enums.ReactionType;
import java.time.Instant;

public record ReactionResponse(
        Long id,
        Long transfusionId,
        ReactionType reactionType,
        ReactionSeverity severity,
        String description,
        Instant reportedAt
) {}