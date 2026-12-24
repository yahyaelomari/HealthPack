package com.yahyaelomari.healthpack.chat.api;

import static com.yahyaelomari.healthpack.chat.support.AsCaller.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.live.Presence;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/** Writing, reading back and what goes along with it, over REST. What arrives live is in LiveChatTest. */
@SpringBootTest
@AutoConfigureMockMvc
class MessageApiTest extends AbstractIntegrationTest {

    private final Caller patient = OtherServices.patient();
    private final Caller practitioner = OtherServices.practitioner();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Presence presence;

    @Autowired
    private JdbcClient jdbc;

    private ChatApi chat;
    private UUID room;

    @BeforeEach
    void theyHaveARoom() throws Exception {
        chat = new ChatApi(mockMvc);
        room = chat.careRoom(patient, practitioner);
    }

    @Test
    void theOtherSideReadsWhatWasWritten() throws Exception {
        UUID clientId = UUID.randomUUID();
        chat.send(patient, room, "My knee hurts <b>again</b> \uD83D\uDE00", clientId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sender").value("PATIENT"))
                .andExpect(jsonPath("$.clientId").value(clientId.toString()))
                .andExpect(jsonPath("$.read").value(false));

        chat.history(practitioner, room, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(1))
                .andExpect(jsonPath("$.messages[0].body").value("My knee hurts <b>again</b> \uD83D\uDE00"))
                // The web app counts them, so "none" has to be an empty list and not null, which isEmpty() lets through
                .andExpect(jsonPath("$.messages[0].citations").isArray())
                .andExpect(jsonPath("$.messages[0].citations").isEmpty())
                .andExpect(jsonPath("$.more").value(false));
    }

    /** By the last message and not by a page number: a new one doesn't move what somebody scrolls through. */
    @Test
    void theHistoryIsReadFromTheNewestBackwards() throws Exception {
        for (int i = 1; i <= 5; i++) {
            chat.write(i % 2 == 0 ? patient : practitioner, room, "Message " + i);
        }
        String newest = chat.history(patient, room, "?size=2")
                .andExpect(jsonPath("$.messages[*].body").value(contains("Message 5", "Message 4")))
                .andExpect(jsonPath("$.more").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        chat.write(patient, room, "Message 6");

        String older = chat.history(patient, room, "?size=2&before=" + JsonPath.read(newest, "$.messages[1].id"))
                .andExpect(jsonPath("$.messages[*].body").value(contains("Message 3", "Message 2")))
                .andExpect(jsonPath("$.more").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        chat.history(patient, room, "?size=2&before=" + JsonPath.read(older, "$.messages[1].id"))
                .andExpect(jsonPath("$.messages[*].body").value(contains("Message 1")))
                .andExpect(jsonPath("$.more").value(false));
    }

    @Test
    void whatIsReadIsKnownToBothSides() throws Exception {
        chat.write(patient, room, "One");
        UUID second = chat.write(patient, room, "Two");
        chat.write(patient, room, "Three");
        chat.rooms(practitioner).andExpect(jsonPath("$.content[0].unread").value(3));

        chat.read(practitioner, room, second).andExpect(status().isNoContent());

        chat.rooms(practitioner).andExpect(jsonPath("$.content[0].unread").value(1));
        chat.history(patient, room, "").andExpect(jsonPath("$.messages[*].read").value(contains(false, true, true)));
    }

    @Test
    void sentAgainItIsThereOnce() throws Exception {
        UUID clientId = UUID.randomUUID();
        String first = chat.send(patient, room, "Hello", clientId)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        chat.send(patient, room, "Hello", clientId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(JsonPath.<String>read(first, "$.id")));

        assertThat(messagesInRoom()).isOne();
        assertThat(facts()).containsExactly("chat-room.opened", "chat-message.sent");
    }

    @Test
    void sentTwiceAtTheSameMomentItIsThereOnce() throws Exception {
        UUID clientId = UUID.randomUUID();
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<Integer> send = () -> {
            start.await();
            return chat.send(patient, room, "Hello", clientId)
                    .andReturn()
                    .getResponse()
                    .getStatus();
        };

        try (ExecutorService both = Executors.newFixedThreadPool(2)) {
            Future<Integer> one = both.submit(send);
            Future<Integer> other = both.submit(send);
            assertThat(List.of(one.get(), other.get())).containsExactlyInAnyOrder(201, 200);
        }

        assertThat(messagesInRoom()).isOne();
    }

    @Test
    void theClientIdOfTheOtherSideIsNotTheirsToUse() throws Exception {
        UUID clientId = UUID.randomUUID();
        chat.send(patient, room, "Hello", clientId).andExpect(status().isCreated());

        chat.send(practitioner, room, "Hello", clientId).andExpect(status().isConflict());

        assertThat(messagesInRoom()).isOne();
    }

    @Test
    void theRoomOfOthersIsNotThere() throws Exception {
        UUID message = chat.write(patient, room, "Only for you");
        UUID nowhere = UUID.randomUUID();
        for (Caller stranger : List.of(OtherServices.patient(), OtherServices.practitioner())) {
            chat.send(stranger, room, "Hello", UUID.randomUUID()).andExpect(status().isNotFound());
            chat.history(stranger, room, "").andExpect(status().isNotFound());
            chat.read(stranger, room, message).andExpect(status().isNotFound());
        }
        chat.send(patient, nowhere, "Hello", UUID.randomUUID()).andExpect(status().isNotFound());
        chat.history(patient, nowhere, "").andExpect(status().isNotFound());
        chat.read(patient, nowhere, message).andExpect(status().isNotFound());

        assertThat(messagesInRoom()).isOne();
    }

    /** Otherwise an ID from another room would tell when something was written there. */
    @Test
    void aMessageOfAnotherRoomIsNotFoundHere() throws Exception {
        UUID elsewhere = chat.write(patient, chat.careRoom(patient, OtherServices.practitioner()), "Hello");

        chat.history(patient, room, "?before=" + elsewhere).andExpect(status().isNotFound());
        chat.read(patient, room, elsewhere).andExpect(status().isNotFound());
    }

    @Test
    void aClosedRoomIsOnlyForReading() throws Exception {
        UUID clientId = UUID.randomUUID();
        chat.send(patient, room, "Hello", clientId);
        chat.close(practitioner, room).andExpect(status().isOk());

        chat.send(patient, room, "Hello?", UUID.randomUUID()).andExpect(status().isConflict());

        // It was sent before the room was closed, so the answer that got lost is given again
        chat.send(patient, room, "Hello", clientId).andExpect(status().isOk());
        chat.history(patient, room, "")
                .andExpect(jsonPath("$.messages.length()").value(1));
    }

    @ParameterizedTest
    @CsvSource({"1, 201", "4000, 201", "4001, 400"})
    void aMessageHasAtMost4000Characters(int length, int expected) throws Exception {
        chat.send(patient, room, "x".repeat(length), UUID.randomUUID()).andExpect(status().is(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\n\t", "a\u0000b"})
    void textThatSaysNothingOrCannotBeStoredIsRefused(String body) throws Exception {
        chat.send(patient, room, body, UUID.randomUUID()).andExpect(status().isBadRequest());

        assertThat(messagesInRoom()).isZero();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            messages | {"body": "Hello"}
            messages | {"clientId": "11111111-1111-4111-8111-111111111111"}
            messages | {"body": "Hello", "clientId": "mine"}
            read     | {}
            read     | {"messageId": "last"}
            """)
    void anIncompleteRequestIsRefused(String path, String body) throws Exception {
        mockMvc.perform(as(patient, post("/api/v1/chat/rooms/{id}/{path}", room, path), body))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"?size=0", "?size=101", "?size=x", "?before=yesterday"})
    void anImpossiblePartOfTheHistoryIsRefused(String query) throws Exception {
        chat.history(patient, room, query).andExpect(status().isBadRequest());
    }

    @Test
    void thirtyMessagesAMinuteAreEnoughForEveryone() throws Exception {
        for (int i = 0; i < 30; i++) {
            chat.write(patient, room, "Hello");
        }

        chat.send(patient, room, "Hello", UUID.randomUUID())
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(containsString("Wait")));

        assertThat(messagesInRoom()).isEqualTo(30);
        chat.send(practitioner, room, "One at a time, please", UUID.randomUUID())
                .andExpect(status().isCreated());
    }

    /** All of one day have the key of the first unread one, and notification-service takes a key only once. */
    @Test
    void whoeverIsAwayHearsOnceThatSomethingWaits() throws Exception {
        UUID first = chat.write(patient, room, "Hello");
        chat.write(patient, room, "Are you there?");

        assertThat(noticeKeys(practitioner.practitionerId()))
                .hasSize(2)
                .containsOnly("chat-message:" + room + ":" + first + ":0");
        assertThat(noticeKeys(patient.patientId())).isEmpty();

        chat.read(practitioner, room, first);
        UUID answer = chat.write(practitioner, room, "Now I am");

        assertThat(noticeKeys(patient.patientId())).containsExactly("chat-message:" + room + ":" + answer + ":0");
    }

    /** The first notice can get lost, for example when the mail server is down for hours. */
    @Test
    void aDayLaterTheNextMessageBringsAnotherNotice() throws Exception {
        UUID first = chat.write(patient, room, "Hello");
        letTimePass("23 hours");
        chat.write(patient, room, "Are you there?");
        letTimePass("1 hour");
        chat.write(patient, room, "Hello?");
        chat.write(patient, room, "Please write back");

        String key = "chat-message:" + room + ":" + first;
        assertThat(noticeKeys(practitioner.practitionerId()))
                .containsExactly(key + ":0", key + ":0", key + ":1", key + ":1");
    }

    @Test
    void whoeverIsConnectedNeedsNoNotice() throws Exception {
        presence.seen(practitioner.practitionerId(), "a tab");

        chat.write(patient, room, "Hello");

        assertThat(noticeKeys(practitioner.practitionerId())).isEmpty();
    }

    /** By moving everything that happened in the room into the past. */
    private void letTimePass(String time) {
        jdbc.sql("UPDATE chat_message SET sent_at = sent_at - CAST(:time AS interval) WHERE room_id = :room")
                .param("time", time)
                .param("room", room)
                .update();
        jdbc.sql("""
                        UPDATE chat_room SET last_activity_at = last_activity_at - CAST(:time AS interval),
                            patient_read_at = patient_read_at - CAST(:time AS interval),
                            practitioner_read_at = practitioner_read_at - CAST(:time AS interval)
                        WHERE id = :room""")
                .param("time", time)
                .param("room", room)
                .update();
    }

    private List<String> noticeKeys(UUID recipient) {
        return jdbc.sql("""
                        SELECT data ->> 'dedupeKey' FROM outbox_message
                        WHERE data ->> 'recipientId' = :recipient ORDER BY position""")
                .param("recipient", recipient.toString())
                .query(String.class)
                .list();
    }

    private List<String> facts() {
        return jdbc.sql("SELECT event ->> 'type' FROM outbox_event WHERE subject = :room ORDER BY position")
                .param("room", room)
                .query(String.class)
                .list();
    }

    private long messagesInRoom() {
        return jdbc.sql("SELECT count(*) FROM chat_message WHERE room_id = :room")
                .param("room", room)
                .query(Long.class)
                .single();
    }
}
