package com.yahyaelomari.healthpack.scheduling.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The time on the clinic's wall. Working hours are written in this zone; everything stored about an appointment is UTC. */
@Configuration
@EnableConfigurationProperties(ReminderProperties.class)
public class ClinicClockConfig {

    @Bean
    Clock clinicClock(@Value("${healthpack.scheduling.zone}") ZoneId zone) {
        return Clock.system(zone);
    }
}
