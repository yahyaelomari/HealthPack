package com.yahyaelomari.healthpack.notification.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param from the sender's address
 * @param webUrl where the web app is, for the button in every email
 */
@Validated
@ConfigurationProperties("healthpack.notification.mail")
public record EmailProperties(
        @NotBlank String from, @NotNull URI webUrl) {}
