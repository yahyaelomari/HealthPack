package com.yahyaelomari.healthpack.scheduling.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param leadTime how long before an appointment the patient is reminded
 * @param sweepInterval how often to look for reminders that are due
 */
@Validated
@ConfigurationProperties("healthpack.scheduling.reminder")
public record ReminderProperties(
        @NotNull Duration leadTime, @NotNull Duration sweepInterval) {}
