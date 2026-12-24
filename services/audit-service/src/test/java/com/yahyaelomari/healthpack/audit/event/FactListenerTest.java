package com.yahyaelomari.healthpack.audit.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

import com.yahyaelomari.healthpack.audit.service.AuditLog;
import com.yahyaelomari.healthpack.audit.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** From a real Kafka into the log. The facts are the examples that the services publishing them are tested with. */
@SpringBootTest(
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.consumer.properties.metadata.max.age.ms=500", // how often it looks for new topics
        })
@DirtiesContext // otherwise it goes on reading next to the tests that follow
class FactListenerTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    static {
        KAFKA.start();
    }

    private static final Duration PATIENCE = Duration.ofSeconds(30);

    private final DefaultKafkaProducerFactory<String, String> producers = new DefaultKafkaProducerFactory<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringSerializer(), new StringSerializer());
    private final KafkaTemplate<String, String> kafka = new KafkaTemplate<>(producers);

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private AuditLog auditLog;

    /**
     * The service looks for new topics now and then, so they are made first. Then it has nothing left to read when a
     * test starts: Mockito can't change what the spy does while another thread is calling it.
     */
    @BeforeEach
    void theServiceReadsTheTopicsAndWaits() {
        List<String> first = new ArrayList<>();
        for (String topic : List.of(
                "healthpack.patients",
                "healthpack.appointments",
                "healthpack.encounters",
                "healthpack.lab-orders",
                "healthpack.lab-alerts",
                "healthpack.practitioners",
                "healthpack.prescriptions",
                "healthpack.invoices",
                "healthpack.consents",
                "healthpack.documents",
                "healthpack.chat-rooms")) {
            String fact = event(UUID.randomUUID());
            send(topic, fact);
            first.add(fact);
        }
        await().atMost(PATIENCE).until(() -> first.stream().allMatch(fact -> timesRecorded(fact) > 0));
    }

    @AfterEach
    void closeProducer() {
        producers.destroy();
    }

    @Test
    void everyFactOfEveryServiceIsRecordedOnceAndInOrder() throws IOException {
        List<String> sent = new ArrayList<>();
        for (String kind : List.of(
                "patients",
                "appointments",
                "encounters",
                "lab-orders",
                "lab-alerts",
                "practitioners",
                "prescriptions",
                "invoices",
                "consents",
                "documents",
                "chat-rooms")) {
            for (JsonNode example : examples(kind)) {
                // The examples have fixed IDs. Another run of this test would find them in the log already
                String fact = example.toString()
                        .replace("eeeeeeee-0000", UUID.randomUUID().toString().substring(0, 13));
                send("healthpack." + kind, fact);
                send("healthpack." + kind, fact);
                sent.add(fact);
            }
        }

        await().atMost(PATIENCE).until(() -> sent.stream().allMatch(fact -> timesRecorded(fact) > 0));

        assertThat(sent).allSatisfy(fact -> assertThat(timesRecorded(fact)).isOne());
        assertThat(sent.stream().filter(fact -> fact.contains("\"patient.")).map(this::positionOf))
                .isSorted();
    }

    @Test
    void aMessageThatIsNoFactIsKeptAndDoesNotHoldUpTheOthers() {
        String next = event(UUID.randomUUID());

        send("healthpack.patients", "not a fact");
        send("healthpack.patients", next.replace("subject", "object"));
        send("healthpack.patients", next);

        await().atMost(PATIENCE).until(() -> timesRecorded(next) > 0);
        assertThat(jdbc.queryForList("SELECT message FROM unreadable_message", String.class))
                .contains("not a fact", next.replace("subject", "object"));
    }

    @Test
    void aFactIsNotSkippedWhenTheDatabaseFails() {
        UUID id = UUID.randomUUID();
        doThrow(new TransientDataAccessResourceException("the database is restarting"))
                .doThrow(new TransientDataAccessResourceException("still restarting"))
                .doCallRealMethod()
                .when(auditLog)
                .append(argThat(fact -> fact != null && fact.id().equals(id)));

        send("healthpack.patients", event(id));

        await().atMost(PATIENCE).until(() -> timesRecorded(event(id)) > 0);
    }

    private void send(String topic, String fact) {
        kafka.send(topic, "one record", fact).join();
    }

    private int timesRecorded(String fact) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM audit_entry WHERE event_id = ?::uuid", Integer.class, idOf(fact));
    }

    private Long positionOf(String fact) {
        return jdbc.queryForObject("SELECT position FROM audit_entry WHERE event_id = ?::uuid", Long.class, idOf(fact));
    }

    private static String idOf(String fact) {
        return JsonMapper.shared().readTree(fact).get("id").asString();
    }

    private static List<JsonNode> examples(String kind) throws IOException {
        return JsonMapper.shared()
                .readTree(new ClassPathResource("events/" + kind + ".json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
    }

    private static String event(UUID id) {
        return """
                {"specversion": "1.0", "id": "%s", "source": "patient-service", "type": "patient.updated",
                 "subject": "bbbbbbbb-0000-4000-8000-000000000001", "time": "2099-01-05T09:00:00Z", "data": {}}""".formatted(id);
    }
}
