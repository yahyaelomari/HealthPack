package com.yahyaelomari.healthpack.billing.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param currency of every new invoice
 * @param paymentDays how long a patient has to pay
 * @param zone decides which day it is when an invoice is issued
 */
@Validated
@ConfigurationProperties("healthpack.billing")
public record BillingProperties(
        @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
        @Min(0) int paymentDays,
        @NotNull ZoneId zone) {}
