package com.damlink.stock.dto;

import com.damlink.stock.domain.UnitStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** PATCH /units/{code}/status : cibles QUARANTINED, AVAILABLE (levée) ou DESTROYED ; motif obligatoire. */
public record UnitStatusUpdateRequest(@NotNull UnitStatus status, @NotBlank @Size(max = 500) String reason) {
}
