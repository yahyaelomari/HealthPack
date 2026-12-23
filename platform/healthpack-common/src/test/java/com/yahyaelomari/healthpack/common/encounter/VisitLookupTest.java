package com.yahyaelomari.healthpack.common.encounter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.grpc.client.GrpcChannelFactory;

/** Against a fake clinical-service that speaks real gRPC. */
class VisitLookupTest {

    private static final UUID VISIT = UUID.randomUUID();
    private static final UUID DOWN = UUID.randomUUID();
    private static final UUID PATIENT = UUID.randomUUID();

    private final FakeClinicalService clinical = new FakeClinicalService();
    private Server server;
    private ManagedChannel channel;
    private VisitLookup visits;

    @BeforeEach
    void startServer() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(clinical)
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
        visits = new VisitLookup(channel, Duration.ofSeconds(1));
    }

    @AfterEach
    void stopServer() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void anOpenVisitSaysWhoseItIs() {
        assertThat(visits.requireOpen(VISIT).getPatientId()).isEqualTo(PATIENT.toString());
    }

    @ParameterizedTest
    @EnumSource(names = {"FINISHED", "CANCELLED"})
    void nothingIsAddedToAClosedVisit(EncounterSummary.Status status) {
        clinical.status = status;

        assertThatThrownBy(() -> visits.requireOpen(VISIT)).isInstanceOf(StatusConflictException.class);
    }

    @Test
    void aVisitThatDoesNotExistIsNotFound() {
        assertThatThrownBy(() -> visits.requireOpen(UUID.randomUUID())).isInstanceOf(VisitNotFoundException.class);
    }

    @Test
    void anOutageIsNotMistakenForNoVisit() {
        assertThatThrownBy(() -> visits.requireOpen(DOWN)).isInstanceOf(VisitsUnavailableException.class);
    }

    @Test
    void onlyAServiceThatNamesTheChannelGetsIt() {
        ApplicationContextRunner service = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(VisitLookupAutoConfiguration.class))
                // A running service has this, and it is what reads "2s" as a duration
                .withInitializer(context ->
                        context.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance()))
                .withBean(GrpcChannelFactory.class, () -> {
                    GrpcChannelFactory channels = mock(GrpcChannelFactory.class);
                    when(channels.createChannel(anyString())).thenReturn(mock(ManagedChannel.class));
                    return channels;
                });

        service.run(context -> assertThat(context).doesNotHaveBean(VisitLookup.class));
        service.withPropertyValues("spring.grpc.client.channel.clinical.target=static://localhost:9504")
                .run(context -> assertThat(context).hasSingleBean(VisitLookup.class));
    }

    private static class FakeClinicalService extends EncounterLookupServiceGrpc.EncounterLookupServiceImplBase {

        private volatile EncounterSummary.Status status = EncounterSummary.Status.IN_PROGRESS;

        @Override
        public void batchGetEncounters(
                BatchGetEncountersRequest request, StreamObserver<BatchGetEncountersResponse> answer) {
            String id = request.getIds(0);
            if (id.equals(DOWN.toString())) {
                answer.onError(Status.UNAVAILABLE.asRuntimeException());
                return;
            }
            BatchGetEncountersResponse.Builder response = BatchGetEncountersResponse.newBuilder();
            if (id.equals(VISIT.toString())) {
                response.addEncounters(EncounterSummary.newBuilder()
                        .setId(id)
                        .setPatientId(PATIENT.toString())
                        .setStatus(status));
            } else {
                response.addMissingIds(id);
            }
            answer.onNext(response.build());
            answer.onCompleted();
        }
    }
}
