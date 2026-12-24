package com.yahyaelomari.healthpack.audit.config;

import com.yahyaelomari.healthpack.audit.repository.ChainVerificationRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** A changed audit log must reach a person, and not wait for somebody to read the log lines. */
@Configuration
public class MetricsConfig {

    @Bean
    MeterBinder auditLogState(ChainVerificationRepository verifications) {
        return registry -> Gauge.builder("healthpack.audit.broken", verifications, MetricsConfig::broken)
                .description("1 when the last check found the audit log changed, otherwise 0")
                .register(registry);
    }

    private static double broken(ChainVerificationRepository verifications) {
        return verifications
                .findFirstByOrderByIdDesc()
                .map(last -> last.isIntact() ? 0.0 : 1.0)
                .orElse(Double.NaN); // never checked, so nobody knows
    }
}
