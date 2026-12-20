package com.damlink.transfusion.dto;

import com.damlink.transfusion.enums.ReactionSeverity;
import com.damlink.transfusion.enums.ReactionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ReactionRequest(
        @NotNull ReactionType reactionType,
        @NotNull ReactionSeverity severity,
        @NotBlank String description
) {}