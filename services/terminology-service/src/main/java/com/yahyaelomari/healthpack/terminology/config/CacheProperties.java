package com.yahyaelomari.healthpack.terminology.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param localSize how many concepts one copy of the service keeps in its own memory
 * @param localFor how long it keeps them there
 * @param sharedFor how long they stay in Redis, for all copies
 */
@Validated
@ConfigurationProperties("healthpack.terminology.cache")
public record CacheProperties(
        @Positive int localSize,
        @NotNull Duration localFor,
        @NotNull Duration sharedFor) {}
