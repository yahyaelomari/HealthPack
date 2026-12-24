package com.yahyaelomari.healthpack.chat.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.Broker;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What other services get from this one: facts in a real Kafka and commands in a real RabbitMQ, compared with the
 * examples that their own tests use.
 */
@SpringBootTest(properties = {"healthpack.scheduled-jobs.enabled=true", "healthpack.outbox.interval=100ms"})
@AutoConfigureMockMvc
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class ChatRoomFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    private static final String SECRET = "my knee hurts";

    private final JsonMapper json = JsonMapper.shared();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private JdbcClient jdbc;

    private ChatApi chat;

    @TestConfiguration
    static class NotificationServiceIsRunning {

        /** It creates this queue; here nobody listens to it. */
        @Bean
        Queue notifySend() {
            return new Queue(ReaderNotices.QUEUE);
        }
    }

    @BeforeEach
    void nothingWaitsFromTheOtherTests() {
        jdbc.sql("DELETE FROM outbox_event").update();
        jdbc.sql("DELETE FROM outbox_message").update();
        // Their jobs may have been stopped halfway, and then the lock stays for minutes
        jdbc.sql("UPDATE shedlock SET lock_until = locked_at").update();
        rabbit.execute(channel -> channel.queuePurge(ReaderNotices.QUEUE));
        chat = new ChatApi(mockMvc);
    }

    @Test
    void readersSeeEverythingThatHappenedInARoomInOrder() throws Exception {
        List<JsonNode> example = example("events/chat-rooms.json").valueStream().toList();
        JsonNode ids = example.getFirst().get("data");
        Caller patient = OtherServices.link(
                example.getFirst().get("actor").asString(),
                UUID.fromString(ids.get("patientId").asString()),
                null);
        Caller practitioner = OtherServices.link(
                example.getLast().get("actor").asString(),
                null,
                UUID.fromString(ids.get("practitionerId").asString()));

        UUID room = chat.careRoom(patient, practitioner);
        UUID message = chat.write(patient, room, SECRET);
        chat.close(practitioner, room);

        List<JsonNode> published = Broker.publishedAbout(ChatRoomFacts.TOPIC, room, 3);
        assertThat(withoutWhatIsNewInEveryRun(published)).isEqualTo(withoutWhatIsNewInEveryRun(example));
        assertThat(published.get(1).path("data").path("messageId").asString()).isEqualTo(message.toString());
        assertThat(published.toString()).doesNotContain(SECRET);
    }

    @Test
    void whoeverIsAwayIsToldWithoutTheText() throws Exception {
        Caller patient = OtherServices.patient();
        Caller practitioner = OtherServices.practitioner();
        UUID room = chat.careRoom(patient, practitioner);

        UUID message = chat.write(practitioner, room, SECRET);

        Message received = rabbit.receive(ReaderNotices.QUEUE, 10_000);
        assertThat(received).isNotNull();
        JsonNode command = json.readTree(received.getBody());
        assertThat(command.propertyNames())
                .containsExactlyInAnyOrderElementsOf(
                        example("messages/notify-send.json").propertyNames());
        assertThat(command.path("dedupeKey").asString()).isEqualTo("chat-message:" + room + ":" + message + ":0");
        assertThat(command.path("recipientType").asString()).isEqualTo("PATIENT");
        assertThat(command.path("recipientId").asString())
                .isEqualTo(patient.patientId().toString());
        assertThat(command.path("template").asString()).isEqualTo("CHAT_MESSAGE");
        assertThat(command.path("priority").asString()).isEqualTo("ROUTINE");
        assertThat(command.path("variables").isEmpty()).isTrue();
        assertThat(Instant.parse(command.path("expiresAt").asString()))
                .isBetween(
                        Instant.now().plus(Duration.ofHours(23)), Instant.now().plus(Duration.ofHours(25)));
        assertThat(command.toString()).doesNotContain(SECRET);
    }

    private JsonNode example(String path) throws IOException {
        return json.readTree(new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8));
    }

    private static List<JsonNode> withoutWhatIsNewInEveryRun(List<JsonNode> facts) {
        return facts.stream()
                .map(fact -> {
                    ObjectNode copy = (ObjectNode) fact.deepCopy();
                    copy.remove(List.of("id", "time", "correlationid", "subject"));
                    if (copy.get("data") instanceof ObjectNode data && data.has("messageId")) {
                        data.put("messageId", "new");
                    }
                    return (JsonNode) copy;
                })
                .toList();
    }
}
