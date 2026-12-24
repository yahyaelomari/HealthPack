package com.yahyaelomari.healthpack.clinical.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.clinical.domain.LabOutcome;
import com.yahyaelomari.healthpack.clinical.exception.LabServiceUnavailableException;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportRequest;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse.Outcome;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.grpc.client.GrpcChannelFactory;

/** Against a fake lab-service that speaks real gRPC. */
class LabClientTest {

    private final FakeLabService lab = new FakeLabService();
    private Server server;
    private ManagedChannel channel;
    private LabClient client;

    @BeforeEach
    void startServer() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name).addService(lab).build().start();
        channel = InProcessChannelBuilder.forName(name).build();
        GrpcChannelFactory channels = mock(GrpcChannelFactory.class);
        when(channels.createChannel("lab")).thenReturn(channel);
        client = new LabClient(channels, Duration.ofSeconds(1));
    }

    @AfterEach
    void stopServer() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @ParameterizedTest
    @CsvSource({"NORMAL, NORMAL", "ABNORMAL, ABNORMAL", "CRITICAL, CRITICAL", "OUTCOME_UNSPECIFIED,"})
    void aReportSaysWhichTestItWasAndHowItWent(Outcome sent, LabOutcome understood) {
        lab.answer = GetLabReportResponse.newBuilder()
                .setFound(true)
                .setCode("24321-2")
                .setDisplay("Basic metabolic panel")
                .setOutcome(sent)
                .build();

        assertThat(client.reportOf(UUID.randomUUID()))
                .contains(new ReportedTest("24321-2", "Basic metabolic panel", understood));
    }

    @Test
    void withoutResultsThereIsNoReport() {
        lab.answer = GetLabReportResponse.getDefaultInstance();

        assertThat(client.reportOf(UUID.randomUUID())).isEmpty();
    }

    @Test
    void anOutageIsNotMistakenForAnOrderWithoutResults() {
        UUID order = UUID.randomUUID();
        lab.problem = Status.UNAVAILABLE;
        assertThatThrownBy(() -> client.reportOf(order)).isInstanceOf(LabServiceUnavailableException.class);

        lab.problem = null;
        lab.answer = null; // never answers, so only the client's deadline ends this call
        assertThatThrownBy(() -> client.reportOf(order)).isInstanceOf(LabServiceUnavailableException.class);
    }

    private static class FakeLabService extends LabReportLookupServiceGrpc.LabReportLookupServiceImplBase {

        private volatile GetLabReportResponse answer;
        private volatile Status problem;

        @Override
        public void getLabReport(GetLabReportRequest request, StreamObserver<GetLabReportResponse> observer) {
            if (problem != null) {
                observer.onError(problem.asRuntimeException());
            } else if (answer != null) {
                observer.onNext(answer);
                observer.onCompleted();
            }
        }
    }
}
