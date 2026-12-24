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
                try {
                    delegate().start(new Learning<>(listener, breaker), headers);
                } catch (RuntimeException e) {
                    // Such as no token from Keycloak. Nobody was asked, and nobody will ever tell us how it ended
                    breaker.releasePermission();
                    throw e;
                }
            }
        };
    }

    /**
     * Tells the breaker how a call went, once, and as soon as that is known: when the answer begins. An answer of the
     * assistant is written for minutes. If only its end counted, three of them would take all trial calls, and
     * everybody else would be refused until they are done.
     */
    private static final class Learning<A> extends SimpleForwardingClientCallListener<A> {

        private final CircuitBreaker breaker;
        private final long started;
        private boolean known; // gRPC calls a listener from one thread at a time

        private Learning(ClientCall.Listener<A> listener, CircuitBreaker breaker) {
            super(listener);
            this.breaker = breaker;
            this.started = breaker.getCurrentTimestamp();
        }

        @Override
        public void onHeaders(Metadata headers) {
            learn(Status.OK);
            super.onHeaders(headers);
        }

        @Override
        public void onClose(Status status, Metadata trailers) {
            learn(status);
            super.onClose(status, trailers);
        }

        private void learn(Status status) {
            if (!known) {
                known = true;
                learnFrom(status, breaker, breaker.getCurrentTimestamp() - started);
            }
        }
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
