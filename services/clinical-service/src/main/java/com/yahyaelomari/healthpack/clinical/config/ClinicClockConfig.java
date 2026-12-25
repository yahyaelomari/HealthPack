package com.yahyaelomari.healthpack.clinical.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The time on the clinic's wall. It decides which day is today, and so which dates are in the future. */
@Configuration
public class ClinicClockConfig {

    @Bean
    Clock clinicClock(@Value("${healthpack.clinical.zone}") ZoneId zone) {
        return Clock.system(zone);
    }

    /** For {@code @Past} and {@code @PastOrPresent} in the requests, which otherwise ask the server's own clock. */
    @Bean
    ValidationConfigurationCustomizer clinicTimeInRequests(Clock clinicClock) {
        return configuration -> configuration.clockProvider(() -> clinicClock);
    }
}
