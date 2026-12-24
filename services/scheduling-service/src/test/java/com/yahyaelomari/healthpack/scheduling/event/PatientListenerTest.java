package com.yahyaelomari.healthpack.scheduling.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.redis.testcontainers.RedisContainer;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientState;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Facts from a real Kafka. The examples are the ones that patient-service, which publishes them, is tested with. */
@SpringBootTest(
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.consumer.properties.metadata.max.age.ms=500", // how often it looks for the topic
        })
@DirtiesContext // otherwise it goes on reading next to the tests that follow
class PatientListenerTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    private static final RedisContainer REDIS = new RedisContainer("redis:8-alpine");

    static {
        KAFKA.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void redis(DynamicPropertyRegistry properties) {
        properties.add("spring.data.redis.host", REDIS::getRedisHost);
        properties.add("spring.data.redis.port", REDIS::getRedisPort);
    }

    private static final UUID EXAMPLE_PATIENT = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");
    private static final Instant TOMORROW = Instant.parse("2099-01-10T09:00:00Z");

    private final DefaultKafkaProducerFactory<String, String> producers = new DefaultKafkaProducerFactory<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringSerializer(), new StringSerializer());
    private final KafkaTemplate<String, String> kafka = new KafkaTemplate<>(producers);

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private PractitionerRepository practitioners;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CacheManager caches;

    private UUID practitioner;
    private List<JsonNode> examples;

    @BeforeEach
    void whatPatientServicePublishes() throws IOException {
        practitioner = practitioners
                .save(new Practitioner("9900000099", "Dr. Jamie Doe", Specialty.values()[0]))
                .getId();
        examples = JsonMapper.shared()
                .readTree(new ClassPathResource("events/patients.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
    }

    @AfterEach
    void leaveNothingBehind() {
        appointments.deleteAll();
        practitioners.deleteById(practitioner);
        jdbc.update("DELETE FROM outbox_event");
        jdbc.update("DELETE FROM outbox_message");
        producers.destroy();
    }

    @Test
    void theComingAppointmentsAreCancelledAndNobodyGetsAMessage() {
        UUID requested = booked(EXAMPLE_PATIENT, TOMORROW, AppointmentStatus.REQUESTED);
        UUID confirmed = booked(EXAMPLE_PATIENT, TOMORROW.plus(Duration.ofDays(1)), AppointmentStatus.CONFIRMED);
        UUID over = booked(EXAMPLE_PATIENT, Instant.parse("2020-01-10T09:00:00Z"), AppointmentStatus.CONFIRMED);
        UUID someoneElses = booked(UUID.randomUUID(), TOMORROW.plus(Duration.ofDays(2)), AppointmentStatus.CONFIRMED);

        // Registered, changed, deactivated and active again, all without an effect, and then died
        examples.forEach(this::send);
        await().atMost(Duration.ofSeconds(30)).until(() -> statusOf(confirmed) == AppointmentStatus.CANCELLED);
        send(examples.getLast()); // the same fact a second time

        Appointment cancelled = appointments.findById(requested).orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(cancelled.getCancelReason()).isEqualTo("The patient has died");
        assertThat(cancelled.getReason()).isEqualTo("check-up");
        assertThat(statusOf(over)).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(statusOf(someoneElses)).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(count("SELECT count(*) FROM outbox_message")).isZero();

        UUID last = booked(EXAMPLE_PATIENT, TOMORROW.plus(Duration.ofDays(3)), AppointmentStatus.REQUESTED);
        send(examples.getLast());
        await().atMost(Duration.ofSeconds(30)).until(() -> statusOf(last) == AppointmentStatus.CANCELLED);
        assertThat(count("SELECT count(*) FROM outbox_event"))
                .isEqualTo(3); // one fact for each, also after the repetition
    }

    /** Otherwise somebody could still book for ten minutes, and nothing would ever cancel that. */
    @ParameterizedTest
    @ValueSource(strings = {"patient.deactivated", "patient.died"})
    void aPatientWhoLeftOrDiedNoLongerCountsAsActive(String type) {
        Cache states = caches.getCache("patient-state");
        states.put(EXAMPLE_PATIENT, PatientState.ACTIVE);
        await().until(() -> states.get(EXAMPLE_PATIENT) != null); // it is written in the background

        examples.stream()
                .filter(fact -> fact.get("type").asString().equals(type))
                .forEach(this::send);

        await().atMost(Duration.ofSeconds(30)).until(() -> states.get(EXAMPLE_PATIENT) == null);
    }

    private UUID booked(UUID patient, Instant start, AppointmentStatus status) {
        Appointment appointment = Appointment.builder()
                .practitionerId(practitioner)
                .patientId(patient)
                .slotStart(start)
                .slotEnd(start.plus(Duration.ofMinutes(30)))
                .reason("check-up")
                .build();
        if (status == AppointmentStatus.CONFIRMED) {
            appointment.confirm();
        }
        return appointments.save(appointment).getId();
    }

    private AppointmentStatus statusOf(UUID id) {
        return appointments.findById(id).orElseThrow().getStatus();
    }

    private int count(String query) {
        return jdbc.queryForObject(query, Integer.class);
    }

    private void send(JsonNode fact) {
        kafka.send("healthpack.patients", fact.get("subject").asString(), fact.toString())
                .join();
    }
}
