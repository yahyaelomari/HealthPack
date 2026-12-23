package com.yahyaelomari.healthpack.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Against a fake identity-service that speaks real gRPC. */
class IdentityClientTest {

    private static final UUID PATIENT_ID = UUID.randomUUID();

    private Server server;
    private ManagedChannel channel;
    private IdentityClient client;

    @BeforeEach
    void startServer() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(new FakeIdentityService())
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
        client = new IdentityClient(channel, Duration.ofSeconds(1));
    }

    @AfterEach
    void stopServer() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void aLinkedLoginHasAPatient() {
        assertThat(client.patientOf("linked")).contains(PATIENT_ID);
    }

    @Test
    void anUnlinkedLoginHasNone() {
        assertThat(client.patientOf("unlinked")).isEmpty();
    }

    @Test
    void anOutageIsNotMistakenForNoPatient() {
        assertThatThrownBy(() -> client.patientOf("down")).isInstanceOf(IdentityUnavailableException.class);
        assertThatThrownBy(() -> client.patientOf("hanging")).isInstanceOf(IdentityUnavailableException.class);
    }

    private static class FakeIdentityService extends IdentityServiceGrpc.IdentityServiceImplBase {

        @Override
        public void resolveSubject(ResolveSubjectRequest request, StreamObserver<ResolveSubjectResponse> observer) {
            ResolveSubjectResponse.Builder response = ResolveSubjectResponse.newBuilder();
            switch (request.getSubject()) {
                case "hanging" -> {
                    return; // only the client's deadline ends this call
                }
                case "down" -> {
                    observer.onError(Status.UNAVAILABLE.asRuntimeException());
                    return;
                }
                case "linked" -> response.setPatientId(PATIENT_ID.toString());
                default -> response.setPractitionerId(UUID.randomUUID().toString());
            }
            observer.onNext(response.build());
            observer.onCompleted();
        }
    }
}
