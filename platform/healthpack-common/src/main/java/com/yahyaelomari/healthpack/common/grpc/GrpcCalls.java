package com.yahyaelomari.healthpack.common.grpc;

import io.grpc.StatusRuntimeException;
import io.grpc.stub.AbstractStub;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** The rules every call to another service follows: it has a deadline, and its failures become the caller's own exceptions. */
public final class GrpcCalls {

    private GrpcCalls() {}

    /**
     * Makes one call and waits for the answer.
     *
     * @param unavailable builds the exception to throw when the other service is down or too slow
     * @return the response, or empty when the other service answered NOT_FOUND
     * @throws StatusRuntimeException for any other gRPC error, because it means a bug and not an outage
     */
    public static <S extends AbstractStub<S>, R> Optional<R> find(
            S stub, Duration deadline, Function<S, R> call, Function<Throwable, RuntimeException> unavailable) {
        try {
            // The deadline starts counting here, so it is set per call and not once on the stub.
            return Optional.of(call.apply(stub.withDeadlineAfter(deadline.toMillis(), TimeUnit.MILLISECONDS)));
        } catch (StatusRuntimeException ex) {
            return switch (ex.getStatus().getCode()) {
                case NOT_FOUND -> Optional.empty();
                case UNAVAILABLE, DEADLINE_EXCEEDED -> throw unavailable.apply(ex);
                default -> throw ex;
            };
        }
    }
}
