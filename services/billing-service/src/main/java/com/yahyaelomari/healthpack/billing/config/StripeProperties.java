package com.yahyaelomari.healthpack.billing.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param apiKey empty when the clinic has no Stripe account yet
 * @param webhookSecret proves that an event came from Stripe
 * @param apiBase where Stripe answers. Tests put a stand-in there
 * @param returnUrl the web app's page of all invoices. Stripe sends the patient back to the one below it that they paid
 */
@Validated
@ConfigurationProperties("healthpack.stripe")
public record StripeProperties(
        String apiKey,
        String webhookSecret,
        @NotBlank String apiBase,
        @NotBlank String returnUrl) {

    /** Without the key and the secret, because a record would print both. */
    @Override
    public String toString() {
        return "StripeProperties[apiBase=" + apiBase + ", returnUrl=" + returnUrl + "]";
    }
}
