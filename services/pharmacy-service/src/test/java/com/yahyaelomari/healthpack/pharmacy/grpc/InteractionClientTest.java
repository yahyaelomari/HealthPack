package com.yahyaelomari.healthpack.pharmacy.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.terminology.TerminologyUnavailableException;
import com.yahyaelomari.healthpack.pharmacy.domain.Interaction;
import com.yahyaelomari.healthpack.pharmacy.domain.Severity;
import com.yahyaelomari.healthpack.pharmacy.exception.InteractionsUnknownException;
import com.yahyaelomari.healthpack.proto.terminology.CheckInteractionsRequest;
import com.yahyaelomari.healthpack.proto.terminology.CheckInteractionsResponse;
import com.yahyaelomari.healthpack.proto.terminology.DrugInteraction;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.grpc.client.GrpcChannelFactory;

/** Against a fake terminology-service that speaks real gRPC. */
class InteractionClientTest {

    private static final String NEW = "312950";
    private static final Set<String> OTHER = Set.of("198039");

    private final FakeTerminologyService terminology = new FakeTerminologyService();
    private Server server;
    private ManagedChannel channel;
    private InteractionClient client;

    @BeforeEach
    void startServer() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(terminology)
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
        GrpcChannelFactory channels = mock(GrpcChannelFactory.class);
        when(channels.createChannel("terminology")).thenReturn(channel);
        client = new InteractionClient(channels, Duration.ofSeconds(1));
    }

    @AfterEach
    void stopServer() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void theNewDrugIsRecognisedOnBothSidesOfAPair() {
        terminology.answer = CheckInteractionsResponse.newBuilder()
                .addInteractions(between(NEW, "sildenafil", "198039", "nitroglycerin"))
                .addInteractions(between("855332", "warfarin", NEW, "sildenafil"))
                .build();

        assertThat(client.find(NEW, Set.of("198039", "855332")))
                .containsExactly(
                        new Interaction(Severity.MAJOR, "an effect", "sildenafil", "198039", "nitroglycerin"),
                        new Interaction(Severity.MAJOR, "an effect", "sildenafil", "855332", "warfarin"));
    }

    @Test
    void whatTheOtherDrugsDoToEachOtherWasDecidedBefore() {
        terminology.answer = CheckInteractionsResponse.newBuilder()
                .addInteractions(between("855332", "warfarin", "308416", "aspirin"))
                .build();

        assertThat(client.find(NEW, Set.of("855332", "308416"))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "CONTRAINDICATED,      CONTRAINDICATED",
        "MAJOR,                MAJOR",
        "MODERATE,             MODERATE",
        "SEVERITY_UNSPECIFIED, CONTRAINDICATED"
    })
    void aSeverityThatNobodyKnowsCountsAsTheWorst(DrugInteraction.Severity sent, Severity understood) {
        terminology.answer = CheckInteractionsResponse.newBuilder()
                .addInteractions(between(NEW, "a", "198039", "b").toBuilder().setSeverity(sent))
                .build();

        assertThat(client.find(NEW, OTHER)).extracting(Interaction::severity).containsExactly(understood);
    }

    @Test
    void theFirstDrugOfAPatientNeedsNoQuestion() {
        terminology.problem = Status.UNAVAILABLE;

        assertThat(client.find(NEW, Set.of())).isEmpty();
        assertThat(terminology.asked).isEmpty();
    }

    @Test
    void moreDrugsThanFitInOneCallAreAskedInSeveral() {
        List<String> others =
                IntStream.range(0, 150).mapToObj(number -> "drug-" + number).toList();
        terminology.answer = CheckInteractionsResponse.newBuilder()
                .addInteractions(
                        between(NEW, "a", "drug-1", "b").toBuilder().setSeverity(DrugInteraction.Severity.MODERATE))
                .addInteractions(between(NEW, "a", "drug-2", "b"))
                .build();

        assertThat(client.find(NEW, others)).extracting(Interaction::severity).isSorted();

        assertThat(terminology.asked)
                .hasSize(2)
                .allSatisfy(request -> assertThat(request.getRxnormCodesList())
                        .hasSizeLessThanOrEqualTo(100)
                        .contains(NEW));
        assertThat(terminology.asked.stream().flatMap(request -> request.getRxnormCodesList().stream()))
                .containsAll(others);
    }

    @Test
    void aDrugThatCannotBeCheckedIsNotTakenForHarmless() {
        terminology.answer =
                CheckInteractionsResponse.newBuilder().addUnknown("198039").build();

        assertThatThrownBy(() -> client.find(NEW, OTHER)).isInstanceOf(InteractionsUnknownException.class);
    }

    @Test
    void anOutageIsNotTakenForHarmless() {
        terminology.problem = Status.UNAVAILABLE;
        assertThatThrownBy(() -> client.find(NEW, OTHER)).isInstanceOf(TerminologyUnavailableException.class);

        terminology.problem = Status.NOT_FOUND;
        assertThatThrownBy(() -> client.find(NEW, OTHER)).isInstanceOf(InteractionsUnknownException.class);

        terminology.problem = null;
        terminology.answer = null; // never answers, so only the client's deadline ends this call
        assertThatThrownBy(() -> client.find(NEW, OTHER)).isInstanceOf(TerminologyUnavailableException.class);
    }

    private static DrugInteraction between(String a, String ingredientA, String b, String ingredientB) {
        return DrugInteraction.newBuilder()
                .setRxnormCodeA(a)
                .setIngredientA(ingredientA)
                .setRxnormCodeB(b)
                .setIngredientB(ingredientB)
                .setSeverity(DrugInteraction.Severity.MAJOR)
                .setEffect("an effect")
                .build();
    }

    private static class FakeTerminologyService extends TerminologyServiceGrpc.TerminologyServiceImplBase {

        private final Queue<CheckInteractionsRequest> asked = new ConcurrentLinkedQueue<>();
        private volatile CheckInteractionsResponse answer;
        private volatile Status problem;

        @Override
        public void checkInteractions(
                CheckInteractionsRequest request, StreamObserver<CheckInteractionsResponse> observer) {
            asked.add(request);
            if (problem != null) {
                observer.onError(problem.asRuntimeException());
            } else if (answer != null) {
                observer.onNext(answer);
                observer.onCompleted();
            }
        }
    }
}
