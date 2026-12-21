package com.yahyaelomari.healthpack.common.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.AbstractStub;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class GrpcCallsTest {

    private final FakeStub stub = new FakeStub(mock(Channel.class), CallOptions.DEFAULT);

    @Test
    void theCallGetsTheDeadline() {
        Optional<Long> secondsLeft = GrpcCalls.find(
                stub,
                Duration.ofSeconds(60),
                s -> s.getCallOptions().getDeadline().timeRemaining(TimeUnit.SECONDS),
                Unavailable::new);

        assertThat(secondsLeft).hasValueSatisfying(left -> assertThat(left).isBetween(50L, 60L));
    }

    @Test
    void notFoundIsAnEmptyAnswer() {
        assertThat(callFailingWith(Status.NOT_FOUND)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(
            value = Status.Code.class,
            names = {"UNAVAILABLE", "DEADLINE_EXCEEDED"})
    void anOutageBecomesTheCallersException(Status.Code code) {
        assertThatThrownBy(() -> callFailingWith(code.toStatus()))
                .isInstanceOf(Unavailable.class)
                .hasCauseInstanceOf(StatusRuntimeException.class);
    }

    @Test
    void anyOtherErrorIsNotHidden() {
        assertThatThrownBy(() -> callFailingWith(Status.INTERNAL)).isInstanceOf(StatusRuntimeException.class);
    }

    private Optional<String> callFailingWith(Status status) {
        return GrpcCalls.find(
                stub,
                Duration.ofSeconds(1),
                s -> {
                    throw status.asRuntimeException();
                },
                Unavailable::new);
    }

    private static class Unavailable extends RuntimeException {
        Unavailable(Throwable cause) {
            super(cause);
        }
    }

    private static class FakeStub extends AbstractStub<FakeStub> {
        FakeStub(Channel channel, CallOptions options) {
            super(channel, options);
        }

        @Override
        protected FakeStub build(Channel channel, CallOptions options) {
            return new FakeStub(channel, options);
        }
    }
}
