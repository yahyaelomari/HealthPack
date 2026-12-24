package com.yahyaelomari.healthpack.billing.config;

import ca.uhn.fhir.context.FhirContext;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({BillingProperties.class, StripeProperties.class})
public class BillingConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public FhirContext fhirContext() {
        return FhirContext.forR4();
    }
}
