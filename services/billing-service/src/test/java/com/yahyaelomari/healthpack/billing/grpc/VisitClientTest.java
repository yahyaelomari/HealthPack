package com.yahyaelomari.healthpack.billing.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.billing.domain.VisitType;
import com.yahyaelomari.healthpack.common.encounter.VisitsUnavailableException;
import com.yahyaelomari.healthpack.proto.encounter.BatchGetEncountersRequest;
import com.yahyaelomari.healthpack.proto.encounter.BatchGetEncountersResponse;
import com.yahyaelomari.healthpack.proto.encounter.EncounterLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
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

/** Against a fake clinical-service that speaks real gRPC. */
class VisitClientTest {

    private final UUID encounter = UUID.randomUUID();
    private final UUID patient = UUID.randomUUID();
    private final FakeClinicalService clinical = new FakeClinicalService();
    private Server server;
    private ManagedChannel channel;
    private VisitClient client;

    @BeforeEach
    void startServer() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(clinical)
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
        GrpcChannelFactory channels = mock(GrpcChannelFactory.class);
        when(channels.createChannel("clinical")).thenReturn(channel);
        client = new VisitClient(channels, Duration.ofSeconds(1));
    }

    @AfterEach
    void stopServer() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @ParameterizedTest
    @CsvSource({
        "AMBULATORY, AMBULATORY",
        "EMERGENCY,  EMERGENCY",
        "INPATIENT,  INPATIENT",
        "VIRTUAL,    VIRTUAL",
        "TYPE_UNSPECIFIED,"
    })
    void aVisitSaysWhoseItIsAndOfWhichType(EncounterSummary.Type sent, VisitType understood) {
        clinical.answer = BatchGetEncountersResponse.newBuilder()
                .addEncounters(EncounterSummary.newBuilder()
                        .setPatientId(patient.toString())
                        .setType(sent))
                .build();

        assertThat(client.find(encounter)).contains(new Visit(patient, understood));
        assertThat(clinical.asked.getIdsList()).containsExactly(encounter.toString());
    }

    @Test
    void anUnknownVisitIsNoError() {
        clinical.answer = BatchGetEncountersResponse.newBuilder()
                .addMissingIds(encounter.toString())
                .build();

        assertThat(client.find(encounter)).isEmpty();
    }

    @Test
    void anOutageIsNotMistakenForAnUnknownVisit() {
        clinical.problem = Status.UNAVAILABLE;
        assertThatThrownBy(() -> client.find(encounter)).isInstanceOf(VisitsUnavailableException.class);

        clinical.problem = null;
        clinical.answer = null; // never answers, so only the client's deadline ends this call
        assertThatThrownBy(() -> client.find(encounter)).isInstanceOf(VisitsUnavailableException.class);
    }

    private static class FakeClinicalService extends EncounterLookupServiceGrpc.EncounterLookupServiceImplBase {

        private volatile BatchGetEncountersRequest asked;
        private volatile BatchGetEncountersResponse answer;
        private volatile Status problem;

        @Override
        public void batchGetEncounters(
                BatchGetEncountersRequest request, StreamObserver<BatchGetEncountersResponse> observer) {
            asked = request;
            if (problem != null) {
                observer.onError(problem.asRuntimeException());
            } else if (answer != null) {
                observer.onNext(answer);
                observer.onCompleted();
            }
        }
    }
}
