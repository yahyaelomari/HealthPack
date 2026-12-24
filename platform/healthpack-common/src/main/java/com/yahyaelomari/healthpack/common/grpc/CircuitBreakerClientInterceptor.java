package com.yahyaelomari.healthpack.common.grpc;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors.CheckedForwardingClientCall;
import io.grpc.ForwardingClientCallListener.SimpleForwardingClientCallListener;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.StatusException;

/**
 * Leaves a service alone for a moment when most calls to it fail. The caller gets the same UNAVAILABLE as before, but at
 * once and not after the deadline, and the service gets the quiet to recover. Each gRPC service has a breaker of its own.
 */
class CircuitBreakerClientInterceptor implements ClientInterceptor {

    private final CircuitBreakerRegistry breakers;

    CircuitBreakerClientInterceptor(CircuitBreakerRegistry breakers) {
        this.breakers = breakers;
    }

    @Override
    public <Q, A> ClientCall<Q, A> interceptCall(MethodDescriptor<Q, A> method, CallOptions options, Channel next) {
        CircuitBreaker breaker = breakers.circuitBreaker(method.getServiceName());
        return new CheckedForwardingClientCall<>(next.newCall(method, options)) {
            @Override
            protected void checkedStart(Listener<A> listener, Metadata headers) throws StatusException {
                if (!breaker.tryAcquirePermission()) {
                    throw Status.UNAVAILABLE
                            .withDescription(breaker.getName() + " did not answer lately, so it is not asked right now")
                            .asException();
                }
                long started = breaker.getCurrentTimestamp();
                delegate()
                        .start(
                                new SimpleForwardingClientCallListener<>(listener) {
                                    @Override
                                    public void onClose(Status status, Metadata trailers) {
                                        learnFrom(status, breaker, breaker.getCurrentTimestamp() - started);
                                        super.onClose(status, trailers);
                                    }
                                },
                                headers);
            }
        };
    }

    /** Only an outage counts against a service. NOT_FOUND or INVALID_ARGUMENT is an answer too. */
    private static void learnFrom(Status status, CircuitBreaker breaker, long duration) {
        switch (status.getCode()) {
            case UNAVAILABLE, DEADLINE_EXCEEDED ->
                breaker.onError(duration, breaker.getTimestampUnit(), status.asRuntimeException());
            // Our side hung up, which says nothing about the other
            case CANCELLED -> breaker.releasePermission();
            default -> breaker.onSuccess(duration, breaker.getTimestampUnit());
        }
    }
}
