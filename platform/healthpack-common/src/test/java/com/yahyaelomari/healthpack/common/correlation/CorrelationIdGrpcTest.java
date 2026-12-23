package com.yahyaelomari.healthpack.common.correlation;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/** A real gRPC call between two services in one process, with an interceptor on each side. */
class CorrelationIdGrpcTest {

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void start() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(new AnswersWithItsCorrelationId())
                .intercept(new CorrelationIdServerInterceptor())
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name)
                .intercept(new CorrelationIdClientInterceptor())
                .build();
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void theOtherServiceLogsUnderTheSameId() {
        String id = UUID.randomUUID().toString();

        try (MDC.MDCCloseable open = CorrelationId.open(id)) {
            assertThat(idSeenByTheOtherService()).isEqualTo(id);
        }
    }

    @Test
    void aCallOutsideAnyRequestGetsItsOwnId() {
        String first = idSeenByTheOtherService();

        assertThat(UUID.fromString(first)).isNotNull();
        assertThat(idSeenByTheOtherService()).isNotEqualTo(first);
    }

    private String idSeenByTheOtherService() {
        return IdentityServiceGrpc.newBlockingStub(channel)
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .resolveSubject(ResolveSubjectRequest.getDefaultInstance())
                .getPatientId();
    }

    private static class AnswersWithItsCorrelationId extends IdentityServiceGrpc.IdentityServiceImplBase {

        @Override
        public void resolveSubject(ResolveSubjectRequest request, StreamObserver<ResolveSubjectResponse> observer) {
            observer.onNext(ResolveSubjectResponse.newBuilder()
                    .setPatientId(String.valueOf(CorrelationId.current()))
                    .build());
            observer.onCompleted();
        }
    }
}
