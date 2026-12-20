package com.damlink.transfusion.messaging;

import com.damlink.transfusion.enums.ReactionSeverity;
import com.damlink.transfusion.enums.ReactionType;

public record ReactionReportedEvent(
        Long reactionId,
        Long transfusionId,
        String unitCode,
        Long hospitalId,
        ReactionSeverity severity,
        ReactionType reactionType
) {}
