package com.yahyaelomari.healthpack.common.correlation;

import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import org.slf4j.MDC;

/**
 * Puts the caller's correlation ID on the log lines of a gRPC call. gRPC may run each step of a call
 * on another thread, so the ID is set around every step and taken off again after it.
 */
class CorrelationIdServerInterceptor implements ServerInterceptor {

    @Override
    public <Q, A> ServerCall.Listener<Q> interceptCall(
            ServerCall<Q, A> call, Metadata headers, ServerCallHandler<Q, A> next) {
        String id = CorrelationId.acceptOrCreate(headers.get(CorrelationIdClientInterceptor.KEY));
        try (MDC.MDCCloseable open = CorrelationId.open(id)) {
            return new WithCorrelationId<>(next.startCall(call, headers), id);
        }
    }

    private static final class WithCorrelationId<Q>
            extends ForwardingServerCallListener.SimpleForwardingServerCallListener<Q> {

        private final String id;

        private WithCorrelationId(ServerCall.Listener<Q> listener, String id) {
            super(listener);
            this.id = id;
        }

        @Override
        public void onMessage(Q message) {
            run(() -> super.onMessage(message));
        }

        @Override
        public void onHalfClose() {
            run(super::onHalfClose);
        }

        @Override
        public void onCancel() {
            run(super::onCancel);
        }

        @Override
        public void onComplete() {
            run(super::onComplete);
        }

        private void run(Runnable step) {
            try (MDC.MDCCloseable open = CorrelationId.open(id)) {
                step.run();
            }
        }
    }
}
