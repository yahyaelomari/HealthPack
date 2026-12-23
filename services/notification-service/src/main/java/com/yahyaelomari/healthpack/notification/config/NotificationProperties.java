package com.yahyaelomari.healthpack.notification.config;

import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * What applies to someone who never changed their preferences.
 *
 * @param timeZone the clinic's, because most patients live near it
 */
@Validated
@ConfigurationProperties("healthpack.notification.defaults")
public record NotificationProperties(
        @NotNull LocalTime quietStart,
        @NotNull LocalTime quietEnd,
        @NotNull ZoneId timeZone) {}
