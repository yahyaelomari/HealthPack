package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.LiveClient;
import com.yahyaelomari.healthpack.chat.support.LiveClient.Frames;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * What a connection may not do, tried against a real RabbitMQ, because it is RabbitMQ that gives some destinations and
 * headers a meaning.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class FrameRulesTest extends AbstractIntegrationTest {

    private static final String SECRET_QUEUE = "chat-test.not-for-browsers";

    private final Caller patient = OtherServices.patient();
    private final Caller practitioner = OtherServices.practitioner();
    private final Caller attacker = OtherServices.patient();

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LiveFrames live;

    @Autowired
    private FrameRules rules;

    @Autowired
    private AmqpAdmin rabbit;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    private ChatApi chat;
    private UUID room;
    private LiveClient patientLive;
    private LiveClient attackerLive;

    @BeforeEach
    void somebodyIsUpToNoGood() throws Exception {
        chat = new ChatApi(mockMvc);
        room = chat.careRoom(patient, practitioner);
        patientLive = LiveClient.connect(port, chat.ticket(patient));
        attackerLive = LiveClient.connect(port, chat.ticket(attacker));
        rabbit.declareQueue(new Queue(SECRET_QUEUE));
        rabbit.purgeQueue(SECRET_QUEUE);
    }

    @AfterEach
    void everybodyLeaves() {
        patientLive.close();
        attackerLive.close();
        rabbit.deleteQueue(SECRET_QUEUE);
    }

    /** Also by a member of the room: a frame that didn't come from the server would look like one that did. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "/topic/rooms.{room}",
                "/topic/practitioners.{practitioner}.alerts",
                "/queue/chat-test.not-for-browsers",
                "/amq/queue/chat-test.not-for-browsers",
                "/exchange/amq.topic/rooms.{room}",
                "/temp-queue/mine",
                "/reply-queue/mine",
                "/user/queue/errors",
                "/user/{login}/queue/errors",
                "/app/rooms.{room}",
                "/app/rooms.{room}.presence",
                "/app/rooms.{room}.message.more",
                "/app/anything",
                "anything"
            })
    void nobodySendsAroundTheServer(String destination) throws Exception {
        try (LiveClient practitionerLive = LiveClient.connect(port, chat.ticket(practitioner))) {
            Frames inRoom = practitionerLive.subscribe("/topic/rooms." + room);
            Frames alerts = practitionerLive.subscribe("/user/queue/alerts");

            patientLive.send(named(destination), "{\"kind\": \"message\", \"forged\": true}");

            assertThat(patientLive.errors().next().path("status").asInt()).isEqualTo(403);
            chat.write(patient, room, "A real one");
            assertThat(inRoom.next("message").path("message").path("body").asString())
                    .isEqualTo("A real one");
            assertThat(inRoom.isEmpty()).isTrue();
            assertThat(alerts.isEmpty()).isTrue();
            assertThat(rabbitTemplate.receive(SECRET_QUEUE)).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/topic/rooms.{room}",
                "/topic/rooms.{ROOM}",
                "/topic/rooms.*",
                "/topic/rooms.#",
                "/topic/#",
                "/topic/*.*",
                "/topic/rooms.{room}.#",
                "/topic/rooms.%2A",
                "/topic/rooms.{room};x",
                "/topic/practitioners.{practitioner}.alerts",
                "/topic/connections.*.errors",
                "/queue/chat-test.not-for-browsers",
                "/amq/queue/chat-test.not-for-browsers",
                "/exchange/amq.topic/#",
                "/temp-queue/mine",
                "/user/queue/alerts",
                "/user/queue/anything",
                "/app/rooms.{room}.message"
            })
    void nobodyListensToOthers(String destination) throws Exception {
        rabbitTemplate.convertAndSend(SECRET_QUEUE, "secret");

        Frames overheard = attackerLive.trySubscribe(named(destination));

        assertThat(attackerLive.errors().next().path("status").asInt()).isEqualTo(403);
        Frames inRoom = patientLive.subscribe("/topic/rooms." + room);
        chat.write(practitioner, room, "Only for you");
        live.alert(
                practitioner.practitionerId(),
                new AlertFrame(UUID.randomUUID(), UUID.randomUUID(), patient.patientId(), Instant.now()));
        inRoom.next("message");
        assertThat(overheard.isEmpty()).isTrue();
        assertThat(rabbitTemplate.receive(SECRET_QUEUE)).as("still there").isNotNull();
    }

    /** The attacker has a room, and everything they send to it is allowed, only not to the room of others. */
    @ParameterizedTest
    @ValueSource(strings = {"message", "typing", "read"})
    void nobodyWritesInTheRoomOfOthers(String what) throws Exception {
        Frames inRoom = patientLive.subscribe("/topic/rooms." + room);
        UUID clientId = UUID.randomUUID();

        attackerLive.send("/app/rooms." + room + "." + what, """
                {"body": "Hello", "clientId": "%s", "messageId": "%s"}""".formatted(clientId, UUID.randomUUID()));

        assertThat(attackerLive.errors().next().path("status").asInt()).isEqualTo(404);
        chat.write(practitioner, room, "Hello");
        assertThat(inRoom.next("message").path("message").path("sender").asString())
                .isEqualTo("PRACTITIONER");
    }

    /** To RabbitMQ these mean: read that queue instead, and keep mine when I'm gone. */
    @Test
    void aSubscriptionCannotNameAQueueOfRabbit() throws Exception {
        rabbitTemplate.convertAndSend(SECRET_QUEUE, "secret");
        StompHeaders headers = new StompHeaders();
        headers.setDestination("/topic/rooms." + room);
        headers.set("x-queue-name", SECRET_QUEUE);
        headers.set("durable", "true");
        headers.set("auto-delete", "false");
        headers.set("exclusive", "false");

        Frames inRoom = patientLive.subscribe(headers);

        chat.write(practitioner, room, "Hello");
        assertThat(inRoom.next("message").path("message").path("body").asString())
                .isEqualTo("Hello");
        assertThat(rabbitTemplate.receive(SECRET_QUEUE)).as("still there").isNotNull();
    }

    /** Nothing here needs them, so they never reach RabbitMQ. */
    @Test
    void otherStompCommandsAreRefused() throws Exception {
        attackerLive.session().acknowledge("1", true);

        assertThat(attackerLive.errors().next().path("status").asInt()).isEqualTo(403);
    }

    /** The 20th is still a good one. Its errors are the first thing that a connection of this test listens to. */
    @Test
    void aConnectionListensToTwentyThingsAtMost() throws Exception {
        String inRoom = "/topic/rooms." + room;
        for (int number = 2; number < 20; number++) {
            patientLive.subscribe(inRoom);
        }
        Frames last = patientLive.subscribe(inRoom);

        Frames oneTooMany = patientLive.trySubscribe(inRoom);

        JsonNode error = patientLive.errors().next();
        assertThat(error.path("status").asInt()).isEqualTo(429);
        assertThat(error.path("destination").asString()).isEqualTo(inRoom);
        chat.write(practitioner, room, "Hello");
        assertThat(last.next("message").path("message").path("body").asString()).isEqualTo("Hello");
        assertThat(oneTooMany.isEmpty()).isTrue();
    }

    @Test
    void whoeverStopsListeningHasThePlaceAgain() throws Exception {
        for (int time = 0; time < 25; time++) {
            StompHeaders headers = new StompHeaders();
            headers.setDestination("/topic/rooms." + room);
            headers.setId("the-same-again");
            patientLive.session().subscribe(headers, new Frames()).unsubscribe();
        }

        Frames inRoom = patientLive.subscribe("/topic/rooms." + room);

        chat.write(practitioner, room, "Hello");
        assertThat(inRoom.next("message").path("message").path("body").asString())
                .isEqualTo("Hello");
        assertThat(patientLive.errors().isEmpty()).isTrue();
    }

    /** RabbitMQ ends a connection that uses an ID twice. But it hears of it later than we count. */
    @Test
    void theSameIdCountsOnceAndWithoutOneNobodyListens() {
        Map<String, Object> connection = new HashMap<>();
        for (int time = 0; time < 25; time++) {
            assertThat(passes(StompCommand.SUBSCRIBE, "the-same-again", connection))
                    .isTrue();
        }
        for (int number = 2; number <= 20; number++) {
            assertThat(passes(StompCommand.SUBSCRIBE, "number " + number, connection))
                    .isTrue();
        }

        assertThat(passes(StompCommand.SUBSCRIBE, "number 21", connection)).isFalse();
        assertThat(passes(StompCommand.UNSUBSCRIBE, "never heard of", connection))
                .isTrue();
        assertThat(passes(StompCommand.SUBSCRIBE, "number 21", connection)).isFalse();
        assertThat(passes(StompCommand.UNSUBSCRIBE, null, connection)).isTrue();
        assertThat(passes(StompCommand.UNSUBSCRIBE, "number 20", connection)).isTrue();
        assertThat(passes(StompCommand.SUBSCRIBE, "number 21", connection)).isTrue();
        assertThat(passes(StompCommand.SUBSCRIBE, null, new HashMap<>())).isFalse();
    }

    /** @param connection what is kept with it as long as it is open */
    private boolean passes(StompCommand command, String id, Map<String, Object> connection) {
        StompHeaderAccessor frame = StompHeaderAccessor.create(command);
        frame.setSessionId("a connection");
        frame.setSessionAttributes(connection);
        frame.setUser(LiveLogin.of(patient));
        if (id != null) {
            frame.setNativeHeader(StompHeaderAccessor.STOMP_ID_HEADER, id);
            frame.setSubscriptionId(id);
        }
        if (command == StompCommand.SUBSCRIBE) {
            frame.setDestination("/user/queue/errors");
        }
        frame.setLeaveMutable(true);
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], frame.getMessageHeaders());
        return rules.preSend(message, null) != null;
    }

    private String named(String destination) {
        return destination
                .replace("{room}", room.toString())
                .replace("{ROOM}", room.toString().toUpperCase())
                .replace("{practitioner}", practitioner.practitionerId().toString())
                .replace("{login}", practitioner.login());
    }
}
