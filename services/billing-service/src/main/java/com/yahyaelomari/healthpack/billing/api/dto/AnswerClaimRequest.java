package com.yahyaelomari.healthpack.billing.api.dto;

import com.yahyaelomari.healthpack.billing.domain.ClaimDecision;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * @param coveredCents what the insurer pays. It belongs to an accepted claim, and only to that
 * @param reason the patient sees it too
 */
public record AnswerClaimRequest(
        @NotNull ClaimDecision decision,
        @Nullable @Min(1) Long coveredCents,
        @Nullable @Size(max = 500) String reason) {}
