package com.yahyaelomari.healthpack.notification.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.notification.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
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
import org.springframework.grpc.client.GrpcChannelFactory;

/** Against a fake patient-service that speaks real gRPC. */
class PatientClientTest {

    private static final UUID WITH_EMAIL = UUID.randomUUID();
    private static final UUID WITHOUT_EMAIL = UUID.randomUUID();
    private static final UUID DIED = UUID.randomUUID();
    private static final UUID DOWN = UUID.randomUUID();
    private static final UUID HANGING = UUID.randomUUID();

    private Server server;
    private ManagedChannel channel;
    private PatientClient client;

    @BeforeEach
    void startServer() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(new FakePatientService())
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
        GrpcChannelFactory channels = mock(GrpcChannelFactory.class);
        when(channels.createChannel("patient")).thenReturn(channel);
        client = new PatientClient(channels, Duration.ofSeconds(1));
    }

    @AfterEach
    void stopServer() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void aPatientIsReachedByEmailUnlessThereIsNoneOrTheyHaveDied() {
        assertThat(client.contactOf(WITH_EMAIL)).contains(new Contact("pat@example.com", "+33612345678", false));
        assertThat(client.contactOf(WITHOUT_EMAIL)).contains(new Contact(null, null, false));
        assertThat(client.contactOf(DIED)).contains(new Contact("pat@example.com", null, true));
        assertThat(client.contactOf(UUID.randomUUID())).isEmpty();
    }

    @Test
    void anOutageIsNotMistakenForAnUnknownPatient() {
        assertThatThrownBy(() -> client.contactOf(DOWN)).isInstanceOf(PatientServiceUnavailableException.class);
        assertThatThrownBy(() -> client.contactOf(HANGING)).isInstanceOf(PatientServiceUnavailableException.class);
    }

    @Test
    void anAddressDoesNotReachTheLogByAccident() {
        assertThat(new Contact("pat@example.com", null, false)).asString().doesNotContain("pat");
    }

    private static class FakePatientService extends PatientLookupServiceGrpc.PatientLookupServiceImplBase {

        @Override
        public void getPatientContact(
                GetPatientContactRequest request, StreamObserver<GetPatientContactResponse> observer) {
            UUID id = UUID.fromString(request.getId());
            if (id.equals(HANGING)) {
                return; // only the client's deadline ends this call
            }
            if (id.equals(DOWN)) {
                observer.onError(Status.UNAVAILABLE.asRuntimeException());
                return;
            }
            GetPatientContactResponse.Builder response = GetPatientContactResponse.newBuilder()
                    .setFound(id.equals(WITH_EMAIL) || id.equals(WITHOUT_EMAIL) || id.equals(DIED))
                    .setDoNotContact(id.equals(DIED));
            if (id.equals(WITH_EMAIL) || id.equals(DIED)) {
                response.setEmail("pat@example.com");
            }
            if (id.equals(WITH_EMAIL)) {
                response.setPhone("+33612345678");
            }
            observer.onNext(response.build());
            observer.onCompleted();
        }
    }
}
