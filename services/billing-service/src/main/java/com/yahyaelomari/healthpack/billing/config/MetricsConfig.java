package com.yahyaelomari.healthpack.billing.config;

import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.repository.PaymentRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** A payment that could neither be finished nor undone ends as FAILED, and a person has to hear of it. */
@Configuration
public class MetricsConfig {

    @Bean
    MeterBinder failedPayments(PaymentRepository payments) {
        return registry -> Gauge.builder(
                        "healthpack.payments.failed", payments, all -> all.countByStatus(PaymentStatus.FAILED))
                .description("Payments that a person has to look at")
                .register(registry);
    }
}
