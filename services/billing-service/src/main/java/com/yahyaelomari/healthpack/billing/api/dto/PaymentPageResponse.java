package com.yahyaelomari.healthpack.billing.api.dto;

import java.util.UUID;

/** @param url Stripe's page, where the patient pays */
public record PaymentPageResponse(UUID paymentId, String url) {}
