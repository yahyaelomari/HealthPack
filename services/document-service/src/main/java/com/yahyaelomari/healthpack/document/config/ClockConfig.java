package com.yahyaelomari.healthpack.document.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ClinicProperties.class, SigningProperties.class})
public class ClockConfig {

    /** A bean, so a test can decide what time it is. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
