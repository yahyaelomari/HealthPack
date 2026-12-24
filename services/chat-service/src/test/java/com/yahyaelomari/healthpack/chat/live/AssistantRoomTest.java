package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.LiveClient;
import com.yahyaelomari.healthpack.chat.support.LiveClient.Frames;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import com.yahyaelomari.healthpack.proto.ai.AskEvent;
import com.yahyaelomari.healthpack.proto.ai.AskRequest;
import com.yahyaelomari.healthpack.proto.ai.Citation;
import com.yahyaelomari.healthpack.proto.ai.End;
import com.yahyaelomari.healthpack.proto.ai.Turn;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/** A patient asks the assistant. A stand-in for ai-service answers, over real gRPC. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class AssistantRoomTest extends AbstractIntegrationTest {

    private static final String DOCUMENT = "13131313-0000-4000-8000-000000000001";

    private final Caller patient = OtherServices.patient();

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Presence presence;

    private ChatApi chat;
    private UUID room;
    private LiveClient live;
    private Frames seen;

    @BeforeEach
    void thePatientHasTheRoomOpen() throws Exception {
        chat = new ChatApi(mockMvc);
        room = chat.assistantRoom(patient);
        live = LiveClient.connect(port, chat.ticket(patient));
        seen = live.subscribe("/topic/rooms." + room);
    }

    @AfterEach
    void thePatientLeaves() {
        live.close();
    }

    @Test
    void theAnswerGrowsAndIsSavedAtTheEnd() throws Exception {
        CompletableFuture<AskRequest> asked = new CompletableFuture<>();
        OtherServices.assistantAnswers((request, answer) -> {
            asked.complete(request);
            answer.onNext(text("Your last visit "));
            answer.onNext(text("was fine."));
            answer.onNext(end());
            answer.onCompleted();
        });

        UUID question = chat.write(patient, room, "How was my last visit?");

        JsonNode first = seen.next("answer");
        assertThat(first.path("messageId").asString()).isEqualTo(question.toString());
        assertThat(first.path("part").asInt()).isZero();
        assertThat(first.path("text").asString()).isEqualTo("Your last visit ");
        assertThat(seen.next("answer").path("part").asInt()).isOne();
        JsonNode whole = seen.next("message").path("message");
        assertThat(whole.path("sender").asString()).isEqualTo("ASSISTANT");
        assertThat(whole.path("body").asString()).isEqualTo("Your last visit was fine.");
        chat.history(patient, room, "")
                .andExpect(jsonPath("$.messages[*].sender").value(contains("ASSISTANT", "PATIENT")))
                .andExpect(jsonPath("$.messages[0].body").value("Your last visit was fine."))
                .andExpect(jsonPath("$.messages[0].citations[0].documentId").value(DOCUMENT))
                .andExpect(jsonPath("$.messages[0].citations[0].page").value(2))
                .andExpect(jsonPath("$.messages[0].citations[0].quote").value("No complaints"));
        assertThat(asked.join().getPatientId()).isEqualTo(patient.patientId().toString());
        assertThat(asked.join().getQuestionId()).isEqualTo(question.toString());
        assertThat(asked.join().getQuestion()).isEqualTo("How was my last visit?");
        assertThat(asked.join().getHistoryList()).isEmpty();
    }

    @Test
    void theAssistantKnowsTheLastTenMessages() throws Exception {
        CompletableFuture<AskRequest> last = new CompletableFuture<>();
        OtherServices.assistantAnswers((request, answer) -> {
            if (request.getQuestion().equals("Question 7")) {
                last.complete(request);
            }
            answer.onNext(text("Answer to " + request.getQuestion()));
            answer.onNext(end());
            answer.onCompleted();
        });
        for (int i = 1; i <= 7; i++) {
            chat.write(patient, room, "Question " + i);
            waitForTheAnswer();
        }

        List<Turn> history = last.get(5, TimeUnit.SECONDS).getHistoryList();
        assertThat(history).hasSize(10);
        assertThat(history.getFirst().getText()).isEqualTo("Question 2");
        assertThat(history.getFirst().getSpeaker()).isEqualTo(Turn.Speaker.PATIENT);
        assertThat(history.getLast().getText()).isEqualTo("Answer to Question 6");
        assertThat(history.getLast().getSpeaker()).isEqualTo(Turn.Speaker.ASSISTANT);
    }

    @ParameterizedTest
    @CsvSource({
        "PERMISSION_DENIED, consent-needed",
        "RESOURCE_EXHAUSTED, limit-reached",
        "UNAVAILABLE, unavailable",
        "INTERNAL, unavailable",
        "OK, unavailable"
    })
    void anAnswerThatBreaksOffIsNotKept(Status.Code how, String reason) throws Exception {
        OtherServices.assistantAnswers((request, answer) -> {
            answer.onNext(text("Your last visit "));
            if (how == Status.Code.OK) {
                answer.onCompleted(); // without the end that belongs there
            } else {
                answer.onError(how.toStatus().asRuntimeException());
            }
        });

        UUID question = chat.write(patient, room, "How was my last visit?");

        JsonNode failed = seen.next("answer-failed");
        assertThat(failed.path("reason").asString()).isEqualTo(reason);
        assertThat(failed.path("messageId").asString()).isEqualTo(question.toString());
        chat.history(patient, room, "")
                .andExpect(jsonPath("$.messages[*].sender").value(contains("PATIENT")));
        chat.rooms(patient).andExpect(jsonPath("$.content[0].answering").value(false));
        chat.write(patient, room, "And now?");
        assertThat(seen.next("answer-failed").path("reason").asString()).isEqualTo(reason);
    }

    @Test
    void anAnswerWithoutTextIsNoAnswer() throws Exception {
        OtherServices.assistantAnswers((request, answer) -> {
            answer.onNext(end());
            answer.onCompleted();
        });

        chat.write(patient, room, "How was my last visit?");

        assertThat(seen.next("answer-failed").path("reason").asString()).isEqualTo("unavailable");
        chat.history(patient, room, "")
                .andExpect(jsonPath("$.messages.length()").value(1));
        chat.rooms(patient).andExpect(jsonPath("$.content[0].answering").value(false));
    }

    /** ai-service has the question and says nothing more. */
    @Test
    void oneQuestionAtATimeAndNoneForEver() throws Exception {
        OtherServices.assistantAnswers((request, answer) -> {});
        UUID clientId = UUID.randomUUID();
        chat.send(patient, room, "How was my last visit?", clientId).andExpect(status().isCreated());

        chat.rooms(patient).andExpect(jsonPath("$.content[0].answering").value(true));
        chat.send(patient, room, "Hello?", UUID.randomUUID()).andExpect(status().isConflict());
        live.send("/app/rooms." + room + ".message", """
                {"body": "Hello?", "clientId": "%s"}""".formatted(UUID.randomUUID()));
        assertThat(live.errors().next().path("status").asInt()).isEqualTo(409);
        chat.send(patient, room, "How was my last visit?", clientId).andExpect(status().isOk());

        assertThat(seen.next("answer-failed").path("reason").asString()).isEqualTo("unavailable");
        chat.rooms(patient).andExpect(jsonPath("$.content[0].answering").value(false));
        chat.history(patient, room, "")
                .andExpect(jsonPath("$.messages.length()").value(1));
    }

    /** The copy of this service that asked is gone, and nobody else knows about the question. */
    @Test
    void aCopyThatDiedWithAQuestionBlocksTheRoomOnlyForAWhile() throws Exception {
        askedBySomebodyWhoDied("+1 minute");
        chat.send(patient, room, "Hello?", UUID.randomUUID()).andExpect(status().isConflict());

        askedBySomebodyWhoDied("-1 second");
        OtherServices.assistantAnswers((request, answer) -> {
            answer.onNext(text("Hello"));
            answer.onNext(end());
            answer.onCompleted();
        });
        chat.write(patient, room, "Hello?");

        waitForTheAnswer();
    }

    /** It was given up, the next question was asked and answered, and then it comes after all. */
    @Test
    void anAnswerThatComesTooLateIsDropped() throws Exception {
        CompletableFuture<StreamObserver<AskEvent>> slow = new CompletableFuture<>();
        OtherServices.assistantAnswers((request, answer) -> {
            if (request.getQuestion().equals("First")) {
                slow.complete(answer);
                return;
            }
            answer.onNext(text("To the second"));
            answer.onNext(end());
            answer.onCompleted();
        });
        chat.write(patient, room, "First");
        StreamObserver<AskEvent> late = slow.get(5, TimeUnit.SECONDS);
        jdbc.sql("UPDATE chat_room SET answer_due_at = now() - interval '1 second' WHERE id = :room")
                .param("room", room)
                .update();
        chat.write(patient, room, "Second");
        waitForTheAnswer();

        late.onNext(text("To the first"));
        late.onNext(end());
        late.onCompleted();

        assertThat(seen.next("answer").path("text").asString()).isEqualTo("To the first");
        await().during(Duration.ofSeconds(1))
                .atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> chat.history(patient, room, "")
                        .andExpect(jsonPath("$.messages[*].body").value(contains("To the second", "Second", "First"))));
    }

    @ParameterizedTest
    @CsvSource({"2000, 201", "2001, 400"})
    void aQuestionIsShorterThanAMessage(int length, int expected) throws Exception {
        OtherServices.assistantAnswers((request, answer) -> answer.onError(Status.UNAVAILABLE.asRuntimeException()));

        chat.send(patient, room, "x".repeat(length), UUID.randomUUID()).andExpect(status().is(expected));
    }

    @Test
    void onlySomebodyWhoLeftIsToldAboutTheAnswer() throws Exception {
        CompletableFuture<StreamObserver<AskEvent>> asked = new CompletableFuture<>();
        OtherServices.assistantAnswers((request, answer) -> {
            if (request.getQuestion().equals("Slow")) {
                asked.complete(answer);
                return;
            }
            answer.onNext(text("Here you are"));
            answer.onNext(end());
            answer.onCompleted();
        });
        chat.write(patient, room, "Quick");
        waitForTheAnswer();
        assertThat(notices()).isZero();

        chat.write(patient, room, "Slow");
        StreamObserver<AskEvent> answer = asked.get(5, TimeUnit.SECONDS);
        live.close();
        await().until(() -> !presence.of(List.of(patient.patientId())).get(patient.patientId()));
        answer.onNext(text("Still here?"));
        answer.onNext(end());
        answer.onCompleted();

        await().until(() -> notices() == 1);
    }

    /** Whoever reads the facts sees that the assistant wrote, and not that the patient did. */
    @Test
    void theFactsNameTheAssistantAndNobodyElse() throws Exception {
        OtherServices.assistantAnswers((request, answer) -> {
            answer.onNext(text("Fine."));
            answer.onNext(end());
            answer.onCompleted();
        });
        chat.write(patient, room, "How was my last visit?");
        waitForTheAnswer();

        List<String> facts =
                jdbc.sql("""
                        SELECT concat_ws(' ', event ->> 'type', event -> 'data' ->> 'sender',
                            event ->> 'actor', event -> 'data' ->> 'practitionerId')
                        FROM outbox_event WHERE subject = :room ORDER BY position""").param("room", room).query(String.class).list();
        assertThat(facts)
                .containsExactly(
                        "chat-room.opened " + patient.login(),
                        "chat-message.sent PATIENT " + patient.login(),
                        "chat-message.sent ASSISTANT");
    }

    private void waitForTheAnswer() throws InterruptedException {
        JsonNode message = seen.next("message").path("message");
        while (!"ASSISTANT".equals(message.path("sender").asString())) {
            message = seen.next("message").path("message");
        }
    }

    private void askedBySomebodyWhoDied(String due) {
        jdbc.sql(
                        "UPDATE chat_room SET question_id = :id, answer_due_at = now() + cast(:due AS interval) WHERE id = :room")
                .param("id", UUID.randomUUID())
                .param("due", due)
                .param("room", room)
                .update();
    }

    private long notices() {
        return jdbc.sql("SELECT count(*) FROM outbox_message WHERE data ->> 'recipientId' = :patient")
                .param("patient", patient.patientId().toString())
                .query(Long.class)
                .single();
    }

    private static AskEvent text(String text) {
        return AskEvent.newBuilder().setText(text).build();
    }

    private static AskEvent end() {
        return AskEvent.newBuilder()
                .setEnd(End.newBuilder()
                        .addCitations(Citation.newBuilder()
                                .setDocumentId(DOCUMENT)
                                .setPage(2)
                                .setQuote("No complaints")))
                .build();
    }
}
