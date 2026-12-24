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

    /** No result by then, for example because nobody asked: it starts over with a new quiet time and new trial calls. */
    private static final Duration LONGEST_TRIAL = Duration.ofMinutes(2);

    private CircuitBreakerRules() {}

    public static CircuitBreakerConfig with(Duration quietTime) {
        return CircuitBreakerConfig.custom()
                .slidingWindowSize(LATEST_CALLS)
                .minimumNumberOfCalls(ENOUGH_CALLS)
                .failureRateThreshold(TOO_MANY_FAILURES_PERCENT)
                .waitDurationInOpenState(quietTime)
                .permittedNumberOfCallsInHalfOpenState(TRIAL_CALLS)
                .maxWaitDurationInHalfOpenState(LONGEST_TRIAL)
                // A long call is no failure: an answer of the assistant is written for minutes
                .slowCallDurationThreshold(Duration.ofDays(365))
                .build();
    }
}
