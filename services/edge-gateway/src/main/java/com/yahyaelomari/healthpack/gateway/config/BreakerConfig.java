package com.yahyaelomari.healthpack.gateway.config;

import com.yahyaelomari.healthpack.common.resilience.CircuitBreakerRules;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.circuitbreaker.resilience4j.ReactiveResilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** A service that doesn't answer is left alone for a moment, by the same rules as between the services. */
@Configuration
public class BreakerConfig {

    @Bean
    Customizer<ReactiveResilience4JCircuitBreakerFactory> breakerForEachRoute(
            @Value("${healthpack.circuit-breaker.quiet-time:10s}") Duration quietTime) {
        CircuitBreakerConfig rules = CircuitBreakerRules.with(quietTime);
        return factory -> factory.configureDefault(route ->
                new Resilience4JConfigBuilder(route).circuitBreakerConfig(rules).build());
    }
}
