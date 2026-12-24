package com.yahyaelomari.healthpack.audit.config;

import com.yahyaelomari.healthpack.audit.domain.ChainHash;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AuditProperties.class)
public class AuditConfig {

    @Bean
    ChainHash chainHash(AuditProperties settings) {
        return new ChainHash(settings.key());
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
