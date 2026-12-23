package com.yahyaelomari.healthpack.document.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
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

    private static final UUID KNOWN = UUID.randomUUID();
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
    void aPatientHasANameAndANumber() {
        assertThat(client.nameOf(KNOWN)).contains(new PatientName("Pat Jones", "P-2026-000001"));
        assertThat(client.nameOf(UUID.randomUUID())).isEmpty();
    }

    @Test
    void anOutageIsNotMistakenForAnUnknownPatient() {
        assertThatThrownBy(() -> client.nameOf(DOWN)).isInstanceOf(PatientServiceUnavailableException.class);
        assertThatThrownBy(() -> client.nameOf(HANGING)).isInstanceOf(PatientServiceUnavailableException.class);
    }

    @Test
    void aNameDoesNotReachTheLogByAccident() {
        assertThat(new PatientName("Pat Jones", "P-2026-000001")).asString().doesNotContain("Pat ", "Jones", "000001");
    }

    private static class FakePatientService extends PatientLookupServiceGrpc.PatientLookupServiceImplBase {

        @Override
        public void getPatient(GetPatientRequest request, StreamObserver<GetPatientResponse> observer) {
            UUID id = UUID.fromString(request.getId());
            if (id.equals(HANGING)) {
                return; // only the client's deadline ends this call
            }
            if (id.equals(DOWN)) {
                observer.onError(Status.UNAVAILABLE.asRuntimeException());
                return;
            }
            GetPatientResponse.Builder response =
                    GetPatientResponse.newBuilder().setFound(id.equals(KNOWN));
            if (id.equals(KNOWN)) {
                response.setFirstName("Pat").setLastName("Jones").setMrn("P-2026-000001");
            }
            observer.onNext(response.build());
            observer.onCompleted();
        }
    }
}
