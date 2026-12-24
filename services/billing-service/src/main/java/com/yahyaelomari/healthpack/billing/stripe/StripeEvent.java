package com.yahyaelomari.healthpack.billing.stripe;

/**
 * Something that happened on a payment page.
 *
 * @param id the same when Stripe sends it again
 */
public record StripeEvent(String id, String type, CheckoutSession session) {}
