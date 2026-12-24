package com.yahyaelomari.healthpack.billing.api.dto;

import com.yahyaelomari.healthpack.billing.domain.ClaimStatus;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * @param coveredCents what the insurer said it pays, in the invoice's currency. Null unless it accepted
 * @param answeredAt null while we wait for the insurer
 */
public record ClaimResponse(
        UUID id,
        UUID invoiceId,
        ClaimStatus status,
        String insurer,
        String memberNumber,
        @Nullable Long coveredCents,
        @Nullable String reason,
        Instant submittedAt,
        @Nullable Instant answeredAt) {}
