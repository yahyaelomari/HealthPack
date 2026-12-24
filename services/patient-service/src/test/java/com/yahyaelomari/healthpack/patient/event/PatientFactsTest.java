package com.yahyaelomari.healthpack.patient.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.patient.api.dto.ContactInfoDto;
import com.yahyaelomari.healthpack.patient.api.dto.PatientResponse;
import com.yahyaelomari.healthpack.patient.api.dto.RegisterPatientRequest;
import com.yahyaelomari.healthpack.patient.api.dto.UpdatePatientRequest;
import com.yahyaelomari.healthpack.patient.domain.Gender;
import com.yahyaelomari.healthpack.patient.service.PatientService;
import com.yahyaelomari.healthpack.patient.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** From a change in the service to the topic in a real Kafka, compared with the example that the readers' tests use. */
@SpringBootTest(properties = {"healthpack.scheduled-jobs.enabled=true", "healthpack.outbox.interval=100ms"})
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class PatientFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    static {
        KAFKA.start();
    }

    private final JsonMapper json = JsonMapper.shared();

    @Autowired
    private PatientService service;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID patient;

    @AfterEach
    void leaveNothingBehind() {
        SecurityContextHolder.clearContext();
        jdbc.update("DELETE FROM patient WHERE id = ?", patient); // committed rows would show up in the other tests
    }

    @Test
    void readersSeeEverythingThatHappenedToAPatientInOrder() throws IOException {
        List<JsonNode> example = json.readTree(
                        new ClassPathResource("events/patients.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
        logIn(example.getFirst().get("actor").asString());

        try (MDC.MDCCloseable ignored = CorrelationId.open("web-app-0001")) {
            PatientResponse registered = service.register(new RegisterPatientRequest(
                    "Pat",
                    "Jones",
                    LocalDate.of(1984, 5, 17),
                    Gender.FEMALE,
                    new ContactInfoDto("pat@example.com", null, null)));
            patient = registered.id();
            rename(registered, "Patricia");
            service.deactivate(patient);
            service.deactivate(patient); // already is: nothing happened, so nothing is said
            service.reactivate(patient);
            service.recordDeath(patient, LocalDate.of(2026, 12, 1));
        }

        List<JsonNode> facts = published(example.size());
        assertThat(facts)
                .map(this::withoutWhatDiffers)
                .isEqualTo(example.stream().map(this::withoutWhatDiffers).toList());
        assertThat(facts.toString()).doesNotContain("Pat", "Jones", "1984-05-17", "example.com");
    }

    @Test
    void savingWithoutAChangeIsNoFactAndTheAnswerFitsTheNextChange() {
        PatientResponse registered = service.register(new RegisterPatientRequest(
                "Pat",
                "Jones",
                LocalDate.of(1984, 5, 17),
                Gender.FEMALE,
                new ContactInfoDto("pat@example.com", null, null)));
        patient = registered.id();

        PatientResponse same = rename(registered, "Pat");
        PatientResponse first = rename(same, "Patricia");
        PatientResponse second = rename(first, "Patty"); // fails if the first answer has an outdated version

        assertThat(second.version()).isEqualTo(registered.version() + 2);
        assertThat(published(3))
                .map(fact -> fact.get("type").asString())
                .containsExactly("patient.registered", "patient.updated", "patient.updated");
    }

    private PatientResponse rename(PatientResponse patient, String firstName) {
        UpdatePatientRequest request = new UpdatePatientRequest(
                firstName,
                "Jones",
                LocalDate.of(1984, 5, 17),
                Gender.FEMALE,
                new ContactInfoDto("pat@example.com", null, null));
        return service.update(patient.id(), request, patient.version());
    }

    private static void logIn(String subject) {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(subject)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    }

    /** The IDs and times are new in every run. Everything else has to be the same. */
    private JsonNode withoutWhatDiffers(JsonNode fact) {
        ObjectNode copy = (ObjectNode)
                json.readTree(fact.toString().replace(fact.get("subject").asString(), "the patient"));
        return (JsonNode) copy.without(List.of("id", "time", "correlationid"));
    }

    private List<JsonNode> published(int expected) {
        Map<String, Object> settings = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,
                UUID.randomUUID().toString(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest",
                // Otherwise asking for the topic creates it, before the service does
                ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG,
                false,
                ConsumerConfig.METADATA_MAX_AGE_CONFIG,
                500);
        List<JsonNode> found = new ArrayList<>();
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                        settings, new StringDeserializer(), new StringDeserializer())
                .createConsumer()) {
            consumer.subscribe(List.of(PatientFacts.TOPIC));
            while (found.size() < expected && System.nanoTime() < end) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> {
                    if (patient.toString().equals(message.key())) {
                        found.add(json.readTree(message.value()));
                    }
                });
            }
        }
        return found;
    }
}
