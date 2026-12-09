package com.damlink.transfusion.messaging;

import com.damlink.transfusion.enums.ReactionSeverity;
import com.damlink.transfusion.enums.ReactionType;
import java.time.Instant;

public record ReactionReportedEvent(
        String eventId,
        String eventType,
        Instant timestamp,
        String unitCode,
        Long transfusionId,
        ReactionSeverity severity,
        ReactionType reactionType
) {}