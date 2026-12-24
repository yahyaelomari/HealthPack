package com.yahyaelomari.healthpack.billing.api.dto;

import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * @param sessionId finds the payment in Stripe's dashboard. Null until Stripe has answered
 * @param paidAt when the money arrived. It stays when the money goes back
 */
public record PaymentResponse(
        UUID id,
        UUID invoiceId,
        PaymentStatus status,
        Money amount,
        @Nullable String sessionId,
        Instant startedAt,
        @Nullable Instant paidAt) {}
