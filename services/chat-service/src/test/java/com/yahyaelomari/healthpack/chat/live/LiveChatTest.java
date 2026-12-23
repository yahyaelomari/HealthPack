package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.LiveClient;
import com.yahyaelomari.healthpack.chat.support.LiveClient.Frames;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.util.UUID;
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
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/** Two people write to each other over real WebSockets and a real RabbitMQ. What is refused is in FrameRulesTest. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class LiveChatTest extends AbstractIntegrationTest {

    private final Caller patient = OtherServices.patient();
    private final Caller practitioner = OtherServices.practitioner();

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbc;

    private ChatApi chat;
    private UUID room;
    private LiveClient patientLive;
    private LiveClient practitionerLive;
    private Frames patientSees;
    private Frames practitionerSees;

    @BeforeEach
    void bothHaveTheRoomOpen() throws Exception {
        chat = new ChatApi(mockMvc);
        room = chat.careRoom(patient, practitioner);
        patientLive = connect(patient);
        practitionerLive = connect(practitioner);
        patientSees = patientLive.subscribe("/topic/rooms." + room);
        practitionerSees = practitionerLive.subscribe("/topic/rooms." + room);
    }

    @AfterEach
    void bothLeave() {
        patientLive.close();
        practitionerLive.close();
    }

    @Test
    void aMessageArrivesOnBothSides() throws Exception {
        UUID clientId = UUID.randomUUID();
        patientLive.send(toRoom("message"), message("My knee hurts", clientId));

        JsonNode frame = practitionerSees.next("message");
        assertThat(frame.path("roomId").asString()).isEqualTo(room.toString());
        assertThat(frame.path("message").path("body").asString()).isEqualTo("My knee hurts");
        assertThat(frame.path("message").path("sender").asString()).isEqualTo("PATIENT");
        // By which the sender knows that it was saved
        assertThat(patientSees.next("message").path("message").path("clientId").asString())
                .isEqualTo(clientId.toString());
        chat.history(practitioner, room, "")
                .andExpect(jsonPath("$.messages[*].id")
                        .value(contains(frame.path("message").path("id").asString())));
    }

    /** The audit log rests on this, and a live connection has no token that says who it is. */
    @Test
    void theFactSaysWhoWroteIt() throws Exception {
        patientLive.send(toRoom("message"), message("Hello", UUID.randomUUID()));
        String id = patientSees.next("message").path("message").path("id").asString();

        assertThat(jdbc.sql("SELECT event ->> 'actor' FROM outbox_event WHERE event -> 'data' ->> 'messageId' = :id")
                        .param("id", id)
                        .query(String.class)
                        .single())
                .isEqualTo(patient.login());
        assertThat(jdbc.sql("SELECT event ->> 'correlationid' FROM outbox_event"
                                + " WHERE event -> 'data' ->> 'messageId' = :id")
                        .param("id", id)
                        .query(String.class)
                        .single())
                .isNotBlank();
    }

    @Test
    void whatIsSentOverRestArrivesLiveToo() throws Exception {
        UUID id = chat.write(practitioner, room, "How are you?");

        assertThat(patientSees.next("message").path("message").path("id").asString())
                .isEqualTo(id.toString());
    }

    @Test
    void messagesArriveInTheOrderTheyWereSent() throws Exception {
        for (int i = 0; i < 20; i++) {
            patientLive.send(toRoom("message"), message("Message " + i, UUID.randomUUID()));
        }

        for (int i = 0; i < 20; i++) {
            assertThat(practitionerSees
                            .next("message")
                            .path("message")
                            .path("body")
                            .asString())
                    .isEqualTo("Message " + i);
        }
    }

    /** The app got no answer and sends it once more. It has to hear about it this time. */
    @Test
    void sentAgainItIsShownAgainAndSavedOnce() throws Exception {
        UUID clientId = UUID.randomUUID();
        patientLive.send(toRoom("message"), message("Hello", clientId));
        patientLive.send(toRoom("message"), message("Hello", clientId));

        assertThat(patientSees.next("message")).isEqualTo(patientSees.next("message"));
        chat.history(patient, room, "")
                .andExpect(jsonPath("$.messages.length()").value(1));
    }

    @Test
    void theOtherSideSeesWhoIsTypingAndWhatWasRead() throws Exception {
        UUID message = chat.write(patient, room, "Hello");

        practitionerLive.send(toRoom("read"), "{\"messageId\": \"" + message + "\"}");
        JsonNode read = patientSees.next("read");
        assertThat(read.path("messageId").asString()).isEqualTo(message.toString());
        assertThat(read.path("side").asString()).isEqualTo("PRACTITIONER");

        practitionerLive.send(toRoom("typing"), "{}");
        assertThat(patientSees.next("typing").path("side").asString()).isEqualTo("PRACTITIONER");
        chat.history(patient, room, "")
                .andExpect(jsonPath("$.messages.length()").value(1));
    }

    @Test
    void whoeverLeavesTheirLastTabIsAway() throws Exception {
        LiveClient secondTab = connect(practitioner);
        chat.rooms(patient).andExpect(jsonPath("$.content[0].online").value(true));

        practitionerLive.close();
        practitionerLive.end();
        chat.rooms(patient).andExpect(jsonPath("$.content[0].online").value(true));

        secondTab.close();
        JsonNode left = patientSees.next("presence");
        while (left.path("online").asBoolean()) {
            left = patientSees.next("presence");
        }
        assertThat(left.path("side").asString()).isEqualTo("PRACTITIONER");
        chat.rooms(patient).andExpect(jsonPath("$.content[0].online").value(false));
    }

    @Test
    void whoeverComesIsSeen() throws Exception {
        practitionerLive.close();
        JsonNode frame = patientSees.next("presence");
        while (frame.path("online").asBoolean()) {
            frame = patientSees.next("presence");
        }

        practitionerLive = connect(practitioner);

        frame = patientSees.next("presence");
        assertThat(frame.path("online").asBoolean()).isTrue();
        assertThat(frame.path("side").asString()).isEqualTo("PRACTITIONER");
    }

    /** 4000 characters of 3 bytes each, the largest message there is. */
    @Test
    void theLongestMessageFitsInAFrame() throws Exception {
        patientLive.send(toRoom("message"), message("\u4F60".repeat(4000), UUID.randomUUID()));

        assertThat(practitionerSees.next("message").path("message").path("body").asString())
                .hasSize(4000);
    }

    @Test
    void aFrameThatIsTooLargeEndsTheConnection() throws Exception {
        patientLive.send(toRoom("message"), message("x".repeat(17 * 1024), UUID.randomUUID()));

        assertThat(patientLive.end().getCode()).isNotEqualTo(1000);
        chat.history(patient, room, "").andExpect(jsonPath("$.messages").isEmpty());
    }

    /** With the status that the REST API gives, and the connection stays open. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            message | {"body": " ", "clientId": "11111111-1111-4111-8111-111111111111"}     | 400 | true
            message | {"body": "Hello"}                                                     | 400 | false
            message | {"body": 5, "clientId": "11111111-1111-4111-8111-111111111111"} oh no | 400 | false
            message | {"body": "Hello", "clientId": "mine"}                                 | 400 | false
            message | ''                                                                    | 400 | false
            read    | {}                                                                    | 400 | false
            read    | {"messageId": "11111111-1111-4111-8111-111111111111"}                 | 404 | false
            """)
    void theSenderHearsWhatWentWrong(String what, String json, int expected, boolean namesTheMessage) throws Exception {
        patientLive.send(toRoom(what), json);

        JsonNode error = patientLive.errors().next();
        assertThat(error.path("status").asInt()).isEqualTo(expected);
        assertThat(error.path("destination").asString()).isEqualTo(toRoom(what));
        assertThat(error.path("clientId").isString()).isEqualTo(namesTheMessage);
        patientLive.send(toRoom("message"), message("Hello", UUID.randomUUID()));
        assertThat(practitionerSees.next("message").path("message").path("body").asString())
                .isEqualTo("Hello");
        assertThat(practitionerLive.errors().isEmpty()).isTrue();
    }

    @Test
    void aClosedRoomTakesNothing() throws Exception {
        chat.close(practitioner, room).andExpect(status().isOk());
        UUID clientId = UUID.randomUUID();

        patientLive.send(toRoom("typing"), "{}");
        patientLive.send(toRoom("message"), message("Hello?", clientId));

        JsonNode error = patientLive.errors().next();
        assertThat(error.path("status").asInt()).isEqualTo(409);
        assertThat(error.path("clientId").asString()).isEqualTo(clientId.toString());
    }

    @Test
    void tooManyMessagesAreRefusedLiveToo() throws Exception {
        for (int i = 0; i < 31; i++) {
            patientLive.send(toRoom("message"), message("Hello", UUID.randomUUID()));
        }

        assertThat(patientLive.errors().next().path("status").asInt()).isEqualTo(429);
        chat.history(patient, room, "?size=100")
                .andExpect(jsonPath("$.messages.length()").value(30));
    }

    /** Some apps name the server or a login when they connect. That must not reach RabbitMQ. */
    @Test
    void whatTheAppSaysAboutRabbitDoesNotMatter() throws Exception {
        StompHeaders headers = new StompHeaders();
        headers.setHost("localhost");
        headers.setLogin("guest");
        headers.setPasscode("wrong");

        try (LiveClient app = LiveClient.connect(port, chat.ticket(patient), headers)) {
            Frames seen = app.subscribe("/topic/rooms." + room);
            chat.write(practitioner, room, "Hello");
            assertThat(seen.next("message").path("message").path("body").asString())
                    .isEqualTo("Hello");
        }
    }

    private LiveClient connect(Caller caller) throws Exception {
        return LiveClient.connect(port, chat.ticket(caller));
    }

    private String toRoom(String what) {
        return "/app/rooms." + room + "." + what;
    }

    private static String message(String body, UUID clientId) {
        return "{\"body\": \"" + body + "\", \"clientId\": \"" + clientId + "\"}";
    }
}
