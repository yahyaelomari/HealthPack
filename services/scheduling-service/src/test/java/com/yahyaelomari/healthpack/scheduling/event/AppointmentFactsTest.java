package com.yahyaelomari.healthpack.scheduling.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.BookAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.RescheduleAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientClient;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientState;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHolds;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.service.AppointmentService;
import com.yahyaelomari.healthpack.scheduling.service.AvailabilityService;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** From a change in the service to the topic in a real Kafka, compared with the example that the readers' tests use. */
@SpringBootTest(
        properties = {
            "healthpack.scheduled-jobs.enabled=true",
            "healthpack.outbox.interval=100ms",
            "spring.rabbitmq.port=1", // nobody there: the messages to the patient have their own test
        })
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class AppointmentFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    static {
        KAFKA.start();
    }

    private final JsonMapper json = JsonMapper.shared();
    private final UUID patientId = UUID.randomUUID();

    @Autowired
    private AppointmentService service;

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private PractitionerRepository practitioners;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private PatientClient patients;

    @MockitoBean
    private AvailabilityService availability;

    @MockitoBean
    private SlotHolds slotHolds;

    private UUID practitionerId;

    @BeforeEach
    void aPractitionerWhoCanBeBooked() {
        // The jobs of an earlier test class may have been stopped halfway, and then their lock stays for minutes
        jdbc.update("UPDATE shedlock SET lock_until = locked_at");
        practitionerId = practitioners
                .save(new Practitioner(
                        UUID.randomUUID().toString().substring(0, 10), "Dr. Jamie Doe", Specialty.values()[0]))
                .getId();
        when(patients.stateOf(any())).thenReturn(PatientState.ACTIVE);
        when(availability.isOffered(any(), any())).thenReturn(true);
    }

    @AfterEach
    void leaveNothingBehind() {
        SecurityContextHolder.clearContext();
        appointments.deleteAll(); // committed rows would show up in the other tests
        practitioners.deleteById(practitionerId);
        jdbc.update("DELETE FROM outbox_message");
    }

    @Test
    void readersSeeEverythingThatHappenedToAnAppointmentInOrder() throws IOException {
        List<JsonNode> example = json.readTree(
                        new ClassPathResource("events/appointments.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
        logIn(example.getFirst().get("actor").asString());
        AppointmentResponse first;
        AppointmentResponse second;
        try (MDC.MDCCloseable ignored = CorrelationId.open("web-app-0001")) {
            first = book("2099-01-10T09:00:00Z");
            AppointmentResponse confirmed = service.confirm(first.id());
            Instant later = Instant.parse("2099-01-11T14:00:00Z");
            service.reschedule(
                    first.id(),
                    new RescheduleAppointmentRequest(later, later.plus(Duration.ofMinutes(30))),
                    confirmed.version());
            second = book("2099-01-10T09:00:00Z");
            service.cancel(second.id(), "a private reason");
            service.complete(first.id());
        }

        List<JsonNode> facts = published(example.size());

        assertThat(factsAbout(first.id().toString(), facts))
                .isEqualTo(factsAbout(example.getFirst().get("subject").asString(), example));
        assertThat(factsAbout(second.id().toString(), facts))
                .isEqualTo(factsAbout(example.get(3).get("subject").asString(), example));
        assertThat(facts.toString()).doesNotContain("private reason");
    }

    private AppointmentResponse book(String start) {
        Instant from = Instant.parse(start);
        return service.book(
                new BookAppointmentRequest(
                        practitionerId, patientId, from, from.plus(Duration.ofMinutes(30)), "a private reason"),
                "me");
    }

    private static void logIn(String subject) {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(subject)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    }

    /** The IDs and times are new in every run. Everything else has to be the same. */
    private List<JsonNode> factsAbout(String appointment, List<JsonNode> facts) {
        return facts.stream()
                .filter(fact -> appointment.equals(fact.get("subject").asString()))
                .map(fact -> {
                    ObjectNode copy = (ObjectNode) json.readTree(fact.toString()
                            .replace(appointment, "the appointment")
                            .replace(fact.at("/data/patientId").asString(), "the patient")
                            .replace(fact.at("/data/practitionerId").asString(), "the practitioner"));
                    return (JsonNode) copy.without(List.of("id", "time", "correlationid"));
                })
                .toList();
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
            consumer.subscribe(List.of(AppointmentFacts.TOPIC));
            while (found.size() < expected && System.nanoTime() < end) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> found.add(json.readTree(message.value())));
            }
        }
        return found;
    }
}
