package com.yahyaelomari.healthpack.ai.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.ai.support.Broker;
import com.yahyaelomari.healthpack.ai.support.OtherServices;
import com.yahyaelomari.healthpack.ai.support.Stored;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The agreed facts, from a real Kafka to the database. */
@SpringBootTest(
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.consumer.properties.metadata.max.age.ms=500", // how often it looks for the topics
            "healthpack.scheduled-jobs.enabled=true", // one of them reads again after a withdrawal
            "healthpack.ai.read-again-interval=500ms",
        })
@DirtiesContext // otherwise it goes on reading next to the tests that follow
@ExtendWith(OutputCaptureExtension.class)
class ListenersTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    private static final String PATIENT = "bbbbbbbb-0000-4000-8000-000000000001";
    private static final String DOCUMENT = "17171717-0000-4000-8000-000000000001";
    private static final Duration LONG_ENOUGH = Duration.ofSeconds(30);

    private final DefaultKafkaProducerFactory<String, String> producers = new DefaultKafkaProducerFactory<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringSerializer(), new StringSerializer());
    private final KafkaTemplate<String, String> kafka = new KafkaTemplate<>(producers);

    @Autowired
    private JdbcClient jdbc;

    private Stored stored;
    private UUID patient;

    @BeforeEach
    void somebody() {
        stored = new Stored(jdbc);
        patient = OtherServices.patientWhoAllowsIt();
    }

    @AfterEach
    void nothingMoreIsSent() {
        producers.destroy();
    }

    @Test
    void aNewDocumentIsReadAndAWithdrawalErasesEverything() throws IOException {
        UUID document = OtherServices.document(patient, "Potassium was normal.");
        send("healthpack.documents", stored(document));
        await().atMost(LONG_ENOUGH)
                .untilAsserted(() -> assertThat(stored.piecesOf(patient)).containsExactly("Potassium was normal."));
        stored.question(patient, "How was my potassium?", Instant.now());

        OtherServices.withdraw(patient);
        send("healthpack.consents", consent(1));

        await().atMost(LONG_ENOUGH).untilAsserted(() -> {
            assertThat(stored.piecesOf(patient)).isEmpty();
            assertThat(stored.questionsOf(patient)).isZero();
        });
    }

    @Test
    void aConsentBringsTheDocumentsThatWereThereBefore() throws IOException {
        for (int number = 1; number <= 3; number++) {
            OtherServices.document(patient, "Document " + number);
        }

        send("healthpack.consents", consent(0));

        await().atMost(LONG_ENOUGH)
                .untilAsserted(() -> assertThat(stored.piecesOf(patient))
                        .containsExactlyInAnyOrder("Document 1", "Document 2", "Document 3"));
    }

    /** An old withdrawal is read only now, but the patient has allowed it again. The documents must be there after it. */
    @Test
    void aLateWithdrawalDoesNotTakeAwayANewConsent() throws IOException {
        OtherServices.document(patient, "Potassium was normal.");
        stored.question(patient, "Before the withdrawal", Instant.now());

        send("healthpack.consents", consent(1));

        await().atMost(LONG_ENOUGH).untilAsserted(() -> {
            assertThat(stored.questionsOf(patient)).isZero();
            assertThat(stored.piecesOf(patient)).containsExactly("Potassium was normal.");
        });
    }

    /** Only the first patient needs Voyage again. The erasure of the second one must not wait for that. */
    @Test
    void anErasureNeverWaitsForTheDocumentsOfSomebodyElse() throws IOException {
        OtherServices.document(patient, "Potassium was normal.");
        UUID other = OtherServices.patient();
        stored.question(other, "How was my potassium?", Instant.now());
        VOYAGE.failsWith(Collections.nCopies(100, 401).toArray(Integer[]::new));

        send("healthpack.consents", consent(1));
        send("healthpack.consents", consent(1).replace(patient.toString(), other.toString()));

        await().atMost(LONG_ENOUGH)
                .untilAsserted(() -> assertThat(stored.questionsOf(other)).isZero());
        assertThat(stored.piecesOf(patient)).isEmpty();
    }

    @Test
    void whenVoyageIsDownTheDocumentComesAgain() throws IOException {
        UUID document = OtherServices.document(patient, "Potassium was normal.");
        VOYAGE.failsWith(401);

        send("healthpack.documents", stored(document));

        await().atMost(LONG_ENOUGH)
                .untilAsserted(() -> assertThat(stored.piecesOf(patient)).hasSize(1));
        assertThat(VOYAGE.requests()).hasSizeGreaterThan(1);
    }

    @Test
    void whatIsNotForTheAssistantHoldsUpNothing(CapturedOutput log) throws IOException {
        UUID document = OtherServices.document(patient, "Potassium was normal.");
        stored.question(patient, "How was my potassium?", Instant.now());

        send("healthpack.consents", "this is not JSON");
        send("healthpack.consents", consent(1).replace("AI_ASSISTANT", "EMAIL_REMINDERS"));
        send("healthpack.consents", consent(0).replace("AI_ASSISTANT", "EMAIL_REMINDERS"));
        send("healthpack.consents", consent(1).replace("consent.withdrawn", "consent.printed"));
        send("healthpack.documents", stored(document).replace("patientId", "somebodyElse"));
        send("healthpack.documents", stored(document).replace("document.stored", "document.printed"));
        UUID other = OtherServices.patientWhoAllowsIt();
        UUID last = OtherServices.document(other, "The last one.");
        send("healthpack.documents", stored(last).replace(patient.toString(), other.toString()));
        send(
                "healthpack.consents",
                consent(1).replace(patient.toString(), UUID.randomUUID().toString()));

        await().atMost(LONG_ENOUGH)
                .untilAsserted(() -> assertThat(stored.piecesOf(other)).hasSize(1));
        assertThat(stored.piecesOf(patient)).isEmpty();
        assertThat(stored.questionsOf(patient)).isEqualTo(1);
        assertThat(OtherServices.timesRead(document)).isZero();
        assertThat(log).doesNotContain("this is not JSON", "somebodyElse");
    }

    private String stored(UUID document) throws IOException {
        return example("documents", 0).replace(DOCUMENT, document.toString()).replace(PATIENT, patient.toString());
    }

    /** @param number 0 for a consent that was given, 1 for one that was taken back */
    private String consent(int number) throws IOException {
        return example("consents", number).replace(PATIENT, patient.toString());
    }

    private static String example(String topic, int number) throws IOException {
        JsonNode examples = JsonMapper.shared()
                .readTree(
                        new ClassPathResource("events/" + topic + ".json").getContentAsString(StandardCharsets.UTF_8));
        return examples.get(number).toString();
    }

    /** With one key, so that the facts of a topic are read in this order. */
    private void send(String topic, String fact) {
        kafka.send(topic, "one-key", fact).join();
    }
}
