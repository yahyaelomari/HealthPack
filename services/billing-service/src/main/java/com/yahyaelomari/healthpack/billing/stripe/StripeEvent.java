package com.yahyaelomari.healthpack.billing.stripe;

import jakarta.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Something that happened on a payment page.
 *
 * @param id the same when Stripe sends it again
 * @param paymentId our ID, if the page is ours. Anything else, or null, if another system made it
 * @param session what we need to know of the page. Ask for it only if the page is ours: another one can lack the amount
 *     and more, and then this fails
 */
public record StripeEvent(String id, String type, @Nullable String paymentId, Supplier<CheckoutSession> session) {}
