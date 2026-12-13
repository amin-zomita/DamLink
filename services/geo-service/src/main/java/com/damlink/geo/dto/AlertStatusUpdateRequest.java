package com.damlink.geo.dto;

import com.damlink.geo.domain.AlertStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** PATCH /geo/alerts/{id}/status : seule cible acceptée CLOSED (sinon 409), reason facultative. */
public record AlertStatusUpdateRequest(@NotNull AlertStatus status, @Size(max = 500) String reason) {
}
