package com.yahyaelomari.healthpack.document.config;

import jakarta.validation.constraints.NotEmpty;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param retryDelays how long to wait after each failure. After one more, the document is given up */
@Validated
@ConfigurationProperties("healthpack.document")
public record RenderProperties(@NotEmpty List<Duration> retryDelays) {}
