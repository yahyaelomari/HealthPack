package com.yahyaelomari.healthpack.common.grpc;

import com.yahyaelomari.healthpack.common.resilience.CircuitBreakerRules;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.grpc.ClientInterceptor;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.grpc.client.GlobalClientInterceptor;

/** Puts a circuit breaker on every gRPC call a service makes. See docs/adr/0019-leave-a-failing-service-alone.md */
@AutoConfiguration
@ConditionalOnClass({ClientInterceptor.class, GlobalClientInterceptor.class})
public class CircuitBreakerAutoConfiguration {

    private final CircuitBreakerRegistry breakers;

    CircuitBreakerAutoConfiguration(@Value("${healthpack.circuit-breaker.quiet-time:10s}") Duration quietTime) {
        this.breakers = CircuitBreakerRegistry.of(CircuitBreakerRules.with(quietTime));
    }

    @Bean
    @GlobalClientInterceptor
    ClientInterceptor circuitBreakerClientInterceptor() {
        return new CircuitBreakerClientInterceptor(breakers);
    }

    /** The state of each breaker as resilience4j.circuitbreaker.state, for the dashboard and the alerts. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MeterRegistry.class)
    static class Metrics {

        @Bean
        TaggedCircuitBreakerMetrics circuitBreakerMetrics(CircuitBreakerAutoConfiguration configuration) {
            return TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(configuration.breakers);
        }
    }
}
