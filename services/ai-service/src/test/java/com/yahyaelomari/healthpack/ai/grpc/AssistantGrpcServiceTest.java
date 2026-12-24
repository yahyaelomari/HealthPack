package com.yahyaelomari.healthpack.ai.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.ai.service.AssistantMemory;
import com.yahyaelomari.healthpack.ai.service.DocumentIndex;
import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.ai.support.OtherServices;
import com.yahyaelomari.healthpack.ai.support.Stored;
import com.yahyaelomari.healthpack.proto.ai.AiAssistantServiceGrpc;
import com.yahyaelomari.healthpack.proto.ai.AskEvent;
import com.yahyaelomari.healthpack.proto.ai.AskRequest;
import com.yahyaelomari.healthpack.proto.ai.Citation;
import com.yahyaelomari.healthpack.proto.ai.Turn;
import com.yahyaelomari.healthpack.proto.ai.Turn.Speaker;
import io.grpc.Grpc;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.LocalGrpcServerPort;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** A question from chat-service to the answer, over a real port, with the real database and Anthropic's own library. */
@SpringBootTest(properties = {"healthpack.ai.longest-answer=8s", "healthpack.ai.questions-per-day=3"})
@ExtendWith(OutputCaptureExtension.class)
class AssistantGrpcServiceTest extends AbstractIntegrationTest {

    private static final String QUESTION = "How was my potassium?";

    @LocalGrpcServerPort
    private int port;

    @Autowired
    private DocumentIndex index;

    @Autowired
    private AssistantMemory memory;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MeterRegistry metrics;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private final List<ManagedChannel> channels = new ArrayList<>();
    private Stored stored;
    private UUID patient;
    private UUID document;

    @BeforeEach
    void aPatientWithADocument() {
        stored = new Stored(jdbc);
        patient = OtherServices.patientWhoAllowsIt();
        document = OtherServices.document(patient, "Lab report", "Potassium 4.1, in the normal range");
        index.read(patient, document);
        VOYAGE.reset();
    }

    @AfterEach
    void hangUp() {
        channels.forEach(ManagedChannel::shutdownNow);
    }

    @Test
    void theAnswerComesInPartsThenOneEndWithTheSources() {
        CLAUDE.does((_, events) -> {
            events.start();
            events.text("Your potassium ");
            events.text("was normal.", 0, "in the normal range");
            events.end("end_turn");
        });
        AskRequest question = question(QUESTION).build();

        List<AskEvent> events = ask(question);

        assertThat(events).extracting(AskEvent::getText).containsExactly("Your potassium ", "was normal.", "");
        assertThat(events.getLast().getEnd().getCitationsList())
                .containsExactly(Citation.newBuilder()
                        .setDocumentId(document.toString())
                        .setPage(2)
                        .setQuote("in the normal range")
                        .build());
        Map<String, Object> row = row(question);
        assertThat(row)
                .containsEntry("question", QUESTION)
                .containsEntry("answer", "Your potassium was normal.")
                .containsEntry("model", "claude-opus-5-6")
                .containsEntry("input_tokens", 412)
                .containsEntry("cache_read_tokens", 780)
                .containsEntry("output_tokens", 57);
        assertThat(row.get("citations").toString())
                .contains(document.toString(), "in the normal range")
                .contains("\"page\": 2");
        assertThat(metrics.timer("healthpack.ai.first-word").count()).isPositive();
    }

    @Test
    void aPartArrivesWhileTheRestIsStillBeingWritten() {
        CountDownLatch firstPartIsThere = new CountDownLatch(1);
        CLAUDE.does((_, events) -> {
            events.start();
            events.text("Your potassium ");
            if (waitFor(firstPartIsThere)) {
                events.text("was normal.");
                events.end("end_turn");
            }
        });

        Iterator<AskEvent> events = as("SERVICE").ask(question(QUESTION).build());

        assertThat(events.next().getText()).isEqualTo("Your potassium ");
        firstPartIsThere.countDown();
        assertThat(events.next().getText()).isEqualTo("was normal.");
        assertThat(events.next().hasEnd()).isTrue();
        assertThat(events.hasNext()).isFalse();
    }

    @Test
    void noNameLeavesOrIsKept(CapturedOutput log) {
        AskRequest question = question("I am Zoé Van Der Berg, zoe.vdb@example.com. How was my potassium?")
                .addHistory(turn(Speaker.PATIENT, "Do you know Zoe Van Der Berg?"))
                .addHistory(turn(Speaker.ASSISTANT, "Yes, Zoé, P-2026-000123."))
                .build();

        ask(question);

        String asked = "I am [name], [email]. How was my potassium?";
        assertThat(VOYAGE.texts()).containsExactly(asked);
        String sent = CLAUDE.requests().getFirst().body().toString();
        assertThat(sent)
                .contains(asked, "Do you know [name]?", "Yes, [name], [patient number].")
                .doesNotContain("Zo", "Van Der Berg", "example.com", patient.toString(), document.toString());
        assertThat(row(question)).containsEntry("question", asked);
        assertThat(log).doesNotContain("potassium", "Berg", "It was normal");
    }

    @Test
    void withoutConsentNothingLeavesAndNothingIsKept() {
        OtherServices.withdraw(patient);

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.PERMISSION_DENIED);

        assertThat(VOYAGE.requests()).isEmpty();
        assertThat(CLAUDE.requests()).isEmpty();
        assertThat(stored.questionsOf(patient)).isZero();
        assertThat(stored.countedQuestionsOf(patient)).isZero();
    }

    @Test
    void theConsentIsAskedForEachQuestion() {
        ask(question(QUESTION).build());

        OtherServices.withdraw(patient);

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.PERMISSION_DENIED);
    }

    /** The race of the answering side: everything was erased while Claude was writing. */
    @Test
    void aWithdrawalWhileTheAnswerIsWrittenLeavesNothing() {
        CLAUDE.does((_, events) -> {
            events.start();
            OtherServices.withdraw(patient);
            memory.erase(patient);
            events.text("Your potassium was normal.");
            events.end("end_turn");
        });

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.PERMISSION_DENIED);

        assertThat(stored.questionsOf(patient)).isZero();
        assertThat(stored.piecesOf(patient)).isEmpty();
    }

    /** The same, only that nothing is erased yet: the fact about it is late, and identity-service alone knows. */
    @Test
    void aWithdrawalCountsBeforeItsFactArrives() {
        CLAUDE.does((_, events) -> {
            events.start();
            OtherServices.withdraw(patient);
            events.text("Your potassium was normal.");
            events.end("end_turn");
        });

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.PERMISSION_DENIED);

        assertThat(stored.questionsOf(patient)).isZero();
    }

    @Test
    void whenNobodyKnowsAboutTheConsentAtTheEndThereIsNoAnswer() {
        CLAUDE.does((_, events) -> {
            events.start();
            events.text("Your potassium was normal.");
            OtherServices.stop("identity");
            events.end("end_turn");
        });

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.UNAVAILABLE);

        assertThat(stored.questionsOf(patient)).isZero();
    }

    @Test
    void whenTheDocumentsHoldNothingClaudeIsNotAsked() {
        AskRequest question = question("Which vaccination did I get?").build();

        List<AskEvent> events = ask(question);

        assertThat(events).hasSize(2);
        assertThat(events.getFirst().getText()).contains("nothing about this in your documents", "emergency");
        assertThat(events.getLast().getEnd().getCitationsList()).isEmpty();
        assertThat(CLAUDE.requests()).isEmpty();
        assertThat(row(question).get("model")).isNull();
        assertThat(row(question).get("citations")).hasToString("[]");
    }

    @Test
    void theDocumentsOfSomebodyElseAreNeverUsed() {
        UUID other = OtherServices.patientWhoAllowsIt();
        index.read(other, OtherServices.document(other, "Potassium 6.9, somebody else's"));

        ask(question(QUESTION).build());

        assertThat(CLAUDE.requests().getFirst().documents())
                .singleElement()
                .satisfies(sent -> assertThat(sent.path("source").path("data").asString())
                        .isEqualTo("Potassium 4.1, in the normal range"));
    }

    @Test
    void theClosestPiecesComeFirstAndNotMoreThanEight() {
        for (int number = 0; number < 10; number++) {
            index.read(
                    patient,
                    OtherServices.document(patient, "Potassium again, number " + number + " with other words"));
        }

        ask(question(QUESTION).build());

        assertThat(CLAUDE.requests().getFirst().documents())
                .hasSize(8)
                .first()
                .satisfies(sent -> assertThat(sent.path("source").path("data").asString())
                        .isEqualTo("Potassium 4.1, in the normal range"));
    }

    @Test
    void afterTheLimitOfTheDayOnlyATryOfAnOldQuestionWorks() {
        AskRequest first = question(QUESTION).build();
        ask(first);
        ask(first);
        ask(question(QUESTION).build());
        ask(question(QUESTION).build());

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.RESOURCE_EXHAUSTED);

        assertThat(ask(first)).isNotEmpty();
        assertThat(stored.questionsOf(patient)).isEqualTo(3);
        assertThat(stored.countedQuestionsOf(patient)).isEqualTo(3);
    }

    @Test
    void takingTheConsentBackDoesNotStartTheLimitAgain() {
        for (int number = 0; number < 3; number++) {
            ask(question(QUESTION).build());
        }

        memory.erase(patient);

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.RESOURCE_EXHAUSTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"refusal", "max_tokens"})
    void anIncompleteAnswerIsNotKept(String stopReason, CapturedOutput log) {
        CLAUDE.does((_, events) -> {
            events.start();
            events.text("Your potassium");
            events.end(stopReason);
        });

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.UNAVAILABLE);

        assertThat(stored.questionsOf(patient)).isZero();
        assertThat(log).contains(stopReason).doesNotContain("potassium");
    }

    @Test
    void aQuestionThatVoyageRefusesHasNoAnswer(CapturedOutput log) {
        VOYAGE.failsWith(400);

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.UNAVAILABLE);

        assertThat(log).doesNotContain("potassium");
    }

    @Test
    void anAnswerThatBreaksOffIsNotKept() {
        CLAUDE.does((_, events) -> {
            events.start();
            events.text("Your potassium");
        });

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.UNAVAILABLE);

        assertThat(stored.questionsOf(patient)).isZero();
    }

    /** A second try that fails doesn't take away what the first one saved. */
    @Test
    void anAnswerThatIsThereStays() {
        AskRequest question = question(QUESTION).build();
        ask(question);
        CLAUDE.does((_, events) -> events.refuse(400, "invalid_request_error"));

        assertThat(statusOf(question.toBuilder())).isEqualTo(Status.Code.UNAVAILABLE);

        assertThat(row(question)).containsEntry("answer", "It was normal.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"identity", "patient"})
    void whenAServiceIsDownThereIsNoAnswer(String service) {
        OtherServices.stop(service);

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.UNAVAILABLE);

        assertThat(VOYAGE.requests()).isEmpty();
        assertThat(stored.questionsOf(patient)).isZero();
    }

    @Test
    void aPatientWhoseNameNobodyKnowsGetsNoAnswer() {
        OtherServices.forget(patient);

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.UNAVAILABLE);

        assertThat(VOYAGE.requests()).isEmpty();
    }

    @Test
    void whenTheCallerHangsUpClaudeIsStopped() throws InterruptedException {
        CLAUDE.does((_, events) -> {
            events.start();
            events.neverEnds();
        });
        Iterator<AskEvent> events = as("SERVICE").ask(question(QUESTION).build());
        assertThat(events.next().getText()).isEqualTo("and ");

        hangUp();

        // Long before the answer would have been stopped anyway
        assertThat(CLAUDE.isHungUpOnWithin(Duration.ofSeconds(4))).isTrue();
        await().untilAsserted(() -> assertThat(stored.questionsOf(patient)).isZero());
    }

    @Test
    void anAnswerThatTakesTooLongIsStopped() throws InterruptedException {
        CLAUDE.does((_, events) -> {
            events.start();
            events.neverEnds();
        });

        assertThat(statusOf(question(QUESTION))).isEqualTo(Status.Code.UNAVAILABLE);

        assertThat(CLAUDE.isHungUpOnWithin(Duration.ofSeconds(4))).isTrue();
        assertThat(stored.questionsOf(patient)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "not-an-id, 11111111-1111-4111-8111-111111111111, How was it?",
        "11111111-1111-4111-8111-111111111111, not-an-id, How was it?",
        "11111111-1111-4111-8111-111111111111, 11111111-1111-4111-8111-111111111111, '  '",
    })
    void aRequestThatMakesNoSenseIsRefused(String patientId, String questionId, String text) {
        AskRequest.Builder request = AskRequest.newBuilder()
                .setPatientId(patientId)
                .setQuestionId(questionId)
                .setQuestion(text);

        assertThat(statusOf(request)).isEqualTo(Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void theLongestQuestionHas2000Characters() {
        String longest = "potassium ".repeat(200).strip() + "?";

        assertThat(longest).hasSize(2000);
        assertThat(ask(question(longest).build())).isNotEmpty();
        assertThat(statusOf(question(longest + "?"))).isEqualTo(Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void aHistoryWithoutASpeakerIsRefusedAndOnlyTheLastTenPartsAreUsed() {
        AskRequest.Builder longHistory = question(QUESTION);
        for (int number = 1; number <= 12; number++) {
            longHistory.addHistory(turn(number % 2 == 1 ? Speaker.PATIENT : Speaker.ASSISTANT, "part " + number));
        }

        ask(longHistory.build());

        assertThat(CLAUDE.requests().getFirst().body().path("messages")).hasSize(11);
        assertThat(CLAUDE.requests().getFirst().body().toString())
                .doesNotContain("part 2\"")
                .contains("part 3\"");
        assertThat(statusOf(question(QUESTION).addHistory(Turn.newBuilder().setText("Who said this?"))))
                .isEqualTo(Status.Code.INVALID_ARGUMENT);
    }

    /** People ask through chat-service, which checks who they are. */
    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN"})
    void thePeopleThemselvesAreNotLetIn(String role) {
        AskRequest question = question(QUESTION).build();

        assertThat(statusOf(as(role), question)).isEqualTo(Status.Code.PERMISSION_DENIED);

        assertThat(CLAUDE.requests()).isEmpty();
    }

    private AskRequest.Builder question(String text) {
        return AskRequest.newBuilder()
                .setPatientId(patient.toString())
                .setQuestionId(UUID.randomUUID().toString())
                .setQuestion(text);
    }

    private static Turn turn(Speaker speaker, String text) {
        return Turn.newBuilder().setSpeaker(speaker).setText(text).build();
    }

    private List<AskEvent> ask(AskRequest question) {
        List<AskEvent> events = new ArrayList<>();
        as("SERVICE").ask(question).forEachRemaining(events::add);
        return events;
    }

    private Status.Code statusOf(AskRequest.Builder question) {
        return statusOf(as("SERVICE"), question.build());
    }

    private static Status.Code statusOf(
            AiAssistantServiceGrpc.AiAssistantServiceBlockingStub stub, AskRequest question) {
        try {
            stub.ask(question).forEachRemaining(_ -> {});
            return Status.Code.OK;
        } catch (StatusRuntimeException e) {
            return e.getStatus().getCode();
        }
    }

    private AiAssistantServiceGrpc.AiAssistantServiceBlockingStub as(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject("somebody")
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        ManagedChannel channel = Grpc.newChannelBuilder("localhost:" + port, InsecureChannelCredentials.create())
                .intercept(new BearerTokenAuthenticationInterceptor(role))
                .build();
        channels.add(channel);
        return AiAssistantServiceGrpc.newBlockingStub(channel).withDeadlineAfter(30, TimeUnit.SECONDS);
    }

    private Map<String, Object> row(AskRequest question) {
        return jdbc.sql("SELECT * FROM rag_query WHERE id = ?")
                .param(UUID.fromString(question.getQuestionId()))
                .query()
                .singleRow();
    }

    private static boolean waitFor(CountDownLatch something) {
        try {
            return something.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
