package com.yahyaelomari.healthpack.notification.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How messages are sent.
 *
 * @param interval how often to look for messages that are due
 * @param retryDelays how long to wait after each failure. After one more, the message is given up
 */
@Validated
@ConfigurationProperties("healthpack.notification.delivery")
public record DeliveryProperties(
        @NotNull Duration interval, @NotNull List<Duration> retryDelays) {}
