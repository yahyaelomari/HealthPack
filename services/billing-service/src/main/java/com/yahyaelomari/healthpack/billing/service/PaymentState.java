package com.yahyaelomari.healthpack.billing.service;

import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.domain.Payment;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * A payment as it was at the end of a transaction, with all that Stripe has to be asked with. While Stripe thinks about
 * it, an event can already have changed the payment.
 *
 * @param key what Stripe knows a repeated request by
 */
record PaymentState(
        UUID id,
        String key,
        PaymentStatus status,
        UUID invoiceId,
        String invoiceNumber,
        Money amount,
        Instant startedAt,
        @Nullable String sessionId,
        @Nullable String pageUrl,
        @Nullable String paymentIntentId) {

    static PaymentState of(Payment payment, Invoice invoice) {
        return new PaymentState(
                payment.getId(),
                payment.getStripeKey(),
                payment.getStatus(),
                invoice.getId(),
                invoice.getNumber(),
                payment.getAmount(),
                payment.getStartedAt(),
                payment.getSessionId(),
                payment.getPageUrl(),
                payment.getPaymentIntentId());
    }
}
