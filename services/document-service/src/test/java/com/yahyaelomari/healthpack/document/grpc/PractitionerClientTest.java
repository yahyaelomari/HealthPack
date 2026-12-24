package com.yahyaelomari.healthpack.document.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.document.exception.SchedulingServiceUnavailableException;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersRequest;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersResponse;
import com.yahyaelomari.healthpack.proto.appointment.PractitionerSummary;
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

/** Against a fake scheduling-service that speaks real gRPC. */
class PractitionerClientTest {

    private static final UUID KNOWN = UUID.randomUUID();
    private static final UUID DOWN = UUID.randomUUID();
    private static final UUID HANGING = UUID.randomUUID();

    private Server server;
    private ManagedChannel channel;
    private PractitionerClient client;

    @BeforeEach
    void startServer() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(new FakeSchedulingService())
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
        GrpcChannelFactory channels = mock(GrpcChannelFactory.class);
        when(channels.createChannel("scheduling")).thenReturn(channel);
        client = new PractitionerClient(channels, Duration.ofSeconds(1));
    }

    @AfterEach
    void stopServer() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void aPractitionerHasAName() {
        assertThat(client.nameOf(KNOWN)).contains("Dr. Jamie Doe");
        assertThat(client.nameOf(UUID.randomUUID())).isEmpty();
    }

    @Test
    void anOutageIsNotMistakenForAnUnknownPractitioner() {
        assertThatThrownBy(() -> client.nameOf(DOWN)).isInstanceOf(SchedulingServiceUnavailableException.class);
        assertThatThrownBy(() -> client.nameOf(HANGING)).isInstanceOf(SchedulingServiceUnavailableException.class);
    }

    private static class FakeSchedulingService extends AppointmentLookupServiceGrpc.AppointmentLookupServiceImplBase {

        @Override
        public void batchGetPractitioners(
                BatchGetPractitionersRequest request, StreamObserver<BatchGetPractitionersResponse> observer) {
            UUID id = UUID.fromString(request.getIds(0));
            if (id.equals(HANGING)) {
                return; // only the client's deadline ends this call
            }
            if (id.equals(DOWN)) {
                observer.onError(Status.UNAVAILABLE.asRuntimeException());
                return;
            }
            BatchGetPractitionersResponse.Builder response = BatchGetPractitionersResponse.newBuilder();
            if (id.equals(KNOWN)) {
                response.addPractitioners(
                        PractitionerSummary.newBuilder().setId(id.toString()).setFullName("Dr. Jamie Doe"));
            }
            observer.onNext(response.build());
            observer.onCompleted();
        }
    }
}
