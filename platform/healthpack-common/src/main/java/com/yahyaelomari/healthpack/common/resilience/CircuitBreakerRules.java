package com.yahyaelomari.healthpack.common.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;

/** When a service that doesn't answer is left alone. The same for calls between services and for the gateway. */
public final class CircuitBreakerRules {

    /** How many of the latest calls count, and how many there must be before anything is concluded from them. */
    private static final int LATEST_CALLS = 20;

    private static final int ENOUGH_CALLS = 10;
    private static final float TOO_MANY_FAILURES_PERCENT = 50;

    /** When the quiet time is over, this many calls find out whether the service is back. */
    private static final int TRIAL_CALLS = 3;

    private CircuitBreakerRules() {}

    public static CircuitBreakerConfig with(Duration quietTime) {
        return CircuitBreakerConfig.custom()
                .slidingWindowSize(LATEST_CALLS)
                .minimumNumberOfCalls(ENOUGH_CALLS)
                .failureRateThreshold(TOO_MANY_FAILURES_PERCENT)
                .waitDurationInOpenState(quietTime)
                .permittedNumberOfCallsInHalfOpenState(TRIAL_CALLS)
                // A long call is no failure: a chat stays connected for hours, and an answer of the assistant is a
                // stream
                .slowCallDurationThreshold(Duration.ofDays(365))
                .build();
    }
}
