package com.damlink.lab.dto;

import com.damlink.lab.domain.RejectionCategory;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DecisionRequest(
        @NotNull Decision decision,
        @Size(max = 500) String reason,
        RejectionCategory reasonCategory) {

    /** Un rejet doit toujours être motivé. */
    @JsonIgnore
    @AssertTrue(message = "reason est obligatoire quand decision vaut REJECTED")
    public boolean isReasonProvidedForRejection() {
        return decision != Decision.REJECTED || (reason != null && !reason.isBlank());
    }
}
