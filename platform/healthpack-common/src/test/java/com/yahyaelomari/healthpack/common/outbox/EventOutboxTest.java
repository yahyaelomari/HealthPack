package com.yahyaelomari.healthpack.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.common.scheduling.ScheduledJobsAutoConfiguration;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The event outbox between a real PostgreSQL and a real Kafka. The tests start the relay themselves. */
@SpringBootTest(
        classes = EventOutboxTest.App.class,
        properties = {
            "spring.application.name=test-service",
            "healthpack.events.topics=test.appointments, test.patients, test-service.steps",
            "healthpack.scheduled-jobs.enabled=true",
            "healthpack.outbox.interval=1h",
        })
class EventOutboxTest {

    private static final String APPOINTMENTS = "test.appointments";
    private static final String PATIENTS = "test.patients";
    private static final String STEPS = "test-service.steps";

    // Started once and never stopped here: Ryuk removes them when the test run ends.
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine").withInitScript("outbox.sql");
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    private static final Set<String> OBSERVED = ConcurrentHashMap.newKeySet();

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({
        DataSourceAutoConfiguration.class,
        DataSourceTransactionManagerAutoConfiguration.class,
        TransactionAutoConfiguration.class,
        JdbcTemplateAutoConfiguration.class,
        JdbcClientAutoConfiguration.class,
        JacksonAutoConfiguration.class,
        KafkaAutoConfiguration.class,
        ScheduledJobsAutoConfiguration.class,
        EventOutboxAutoConfiguration.class,
    })
    static class App {

        @Bean
        ObservationRegistry observations() {
            ObservationRegistry registry = ObservationRegistry.create();
            registry.observationConfig().observationHandler(new ObservationHandler<>() {
                @Override
                public void onStart(Observation.Context context) {
                    OBSERVED.add(context.getName());
                }

                @Override
                public boolean supportsContext(Observation.Context context) {
                    return true;
                }
            });
            return registry;
        }
    }

    @Autowired
    private EventOutbox outbox;

    @Autowired
    private EventRelay relay;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private LockProvider locks;

    @Autowired
    private OutboxAge age;

    private final UUID appointment = UUID.randomUUID();

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry properties) {
        POSTGRES.start();
        KAFKA.start();
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
        properties.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @BeforeEach
    void emptyOutbox() {
        jdbc.sql("DELETE FROM outbox_event").update();
    }

    @AfterEach
    void logOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aFactArrivesAsACloudEventThatSaysWhatHappenedAndWhoseRequestItWas() {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("login-7")
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
        UUID id;
        try (MDC.MDCCloseable ignored = CorrelationId.open("web-app-0001")) {
            id = store(APPOINTMENTS, "appointment.booked", appointment, Map.of("patientId", "42"));
        }

        relay.publishWaiting();

        ConsumerRecord<String, String> published =
                published(APPOINTMENTS, appointment, 1).getFirst();
        assertThat(new String(published.headers().lastHeader("content-type").value(), StandardCharsets.UTF_8))
                .startsWith("application/cloudevents+json");
        JsonNode event = JsonMapper.shared().readTree(published.value());
        assertThat(Instant.parse(event.get("time").asString())).isCloseTo(Instant.now(), within(1, ChronoUnit.MINUTES));
        assertThat(event).isEqualTo(JsonMapper.shared().readTree("""
                {"specversion": "1.0", "id": "%s", "source": "test-service", "type": "appointment.booked",
                 "subject": "%s", "time": "%s", "datacontenttype": "application/json",
                 "correlationid": "web-app-0001", "actor": "login-7", "data": {"patientId": "42"}}
                """.formatted(
                        id, appointment, event.get("time").asString())));
        assertThat(waiting()).isZero();
    }

    @Test
    void aFactThatAScheduledJobCausedNamesNobody() {
        store(APPOINTMENTS, "appointment.booked", appointment, Map.of());

        relay.publishWaiting();

        JsonNode event = JsonMapper.shared()
                .readTree(published(APPOINTMENTS, appointment, 1).getFirst().value());
        assertThat(event.has("actor")).isFalse();
        assertThat(event.has("correlationid")).isFalse();
    }

    @Test
    void howLongTheOldestFactHasBeenWaitingIsReported() {
        MeterRegistry meters = new SimpleMeterRegistry();
        age.bindTo(meters);
        Gauge seconds =
                meters.get("healthpack.outbox.age").tag("outbox", "events").gauge();
        assertThat(seconds.value()).isZero();

        store(APPOINTMENTS, "appointment.booked", appointment, Map.of());
        jdbc.sql("UPDATE outbox_event SET created_at = now() - interval '90 seconds'")
                .update();

        assertThat(seconds.value()).isBetween(90.0, 120.0);
    }

    @Test
    void publishingIsObservedSoThatItsTraceGoesOn() {
        OBSERVED.clear();
        store(APPOINTMENTS, "appointment.booked", appointment, Map.of());

        relay.publishWaiting();

        assertThat(OBSERVED).contains("spring.kafka.template");
    }

    @Test
    void aFactDisappearsWithTheChangeItBelongsTo() {
        transaction.executeWithoutResult(tx -> {
            outbox.add(APPOINTMENTS, "appointment.booked", appointment, Map.of());
            tx.setRollbackOnly();
        });

        assertThat(waiting()).isZero();
    }

    @Test
    void aFactThatBelongsToNoTransactionIsRefused() {
        Map<String, String> data = Map.of();

        assertThatThrownBy(() -> outbox.add(APPOINTMENTS, "appointment.booked", appointment, data))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void aTopicThatTheServiceDoesNotNameIsRefused() {
        assertThatThrownBy(() -> store("test.apointments", "appointment.booked", appointment, Map.of()))
                .hasMessageContaining("healthpack.events.topics");
    }

    @Test
    void factsAboutOneRecordArriveInTheOrderTheyHappenedEvenAcrossBatches() {
        transaction.executeWithoutResult(tx -> IntStream.range(0, 250)
                .forEach(number -> outbox.add(APPOINTMENTS, "appointment.moved", appointment, number)));

        relay.publishWaiting();

        assertThat(published(APPOINTMENTS, appointment, 250))
                .extracting(message -> JsonMapper.shared()
                        .readTree(message.value())
                        .get("data")
                        .asInt())
                .containsExactlyElementsOf(IntStream.range(0, 250).boxed().toList());
        assertThat(waiting()).isZero();
    }

    @Test
    void aFactThatKafkaRefusesIsNotOvertakenAndHoldsUpOnlyItsOwnTopic() {
        store(APPOINTMENTS, "appointment.booked", appointment, "x".repeat(2_000_000)); // over Kafka's limit
        store(APPOINTMENTS, "appointment.cancelled", appointment, Map.of());
        UUID patient = UUID.randomUUID();
        store(PATIENTS, "patient.registered", patient, Map.of());

        relay.publishWaiting();

        assertThat(published(PATIENTS, patient, 1)).hasSize(1);
        assertThat(waiting()).isEqualTo(2);
    }

    @Test
    void factsWaitWhenKafkaWasNeverThere() {
        store(APPOINTMENTS, "appointment.booked", appointment, Map.of());
        Map<String, Object> nobodyThere = Map.of("bootstrap.servers", "localhost:1");
        Set<String> topics = Set.of(APPOINTMENTS);

        EventTopics unreachable = new EventTopics(nobodyThere, topics, "test-service");
        new EventRelay(jdbc, new KafkaSender(nobodyThere, unreachable, ObservationRegistry.NOOP), topics)
                .publishWaiting();
        assertThat(waiting()).isOne();

        relay.publishWaiting();
        assertThat(waiting()).isZero();
    }

    @Test
    void factsWaitWhileKafkaIsDownAndKeepTheirOrder() {
        store(APPOINTMENTS, "appointment.booked", appointment, 0);
        relay.publishWaiting();
        store(APPOINTMENTS, "appointment.confirmed", appointment, 1);
        store(APPOINTMENTS, "appointment.cancelled", appointment, 2);

        KAFKA.getDockerClient().pauseContainerCmd(KAFKA.getContainerId()).exec();
        try {
            relay.publishWaiting();
            assertThat(waiting()).isEqualTo(2);
        } finally {
            KAFKA.getDockerClient().unpauseContainerCmd(KAFKA.getContainerId()).exec();
        }
        relay.publishWaiting();

        assertThat(waiting()).isZero();
        // What was underway when Kafka stopped may arrive twice, and that is all that may happen
        assertThat(published(APPOINTMENTS, appointment, 3))
                .extracting(message -> JsonMapper.shared()
                        .readTree(message.value())
                        .get("type")
                        .asString())
                .startsWith("appointment.booked", "appointment.confirmed")
                .endsWith("appointment.cancelled");
    }

    @Test
    void theRelayDoesNothingWhileAnotherCopyOfTheServiceIsPublishing() {
        store(APPOINTMENTS, "appointment.booked", appointment, Map.of());
        SimpleLock otherCopy = locks.lock(
                        new LockConfiguration(Instant.now(), "event-relay", Duration.ofMinutes(1), Duration.ZERO))
                .orElseThrow();

        relay.publishWaiting();
        assertThat(waiting()).isOne();

        otherCopy.unlock();
        relay.publishWaiting();
        assertThat(waiting()).isZero();
    }

    @Test
    void aTopicKeepsItsFactsForeverAndHasRoomForSeveralReaders() throws Exception {
        store(APPOINTMENTS, "appointment.booked", appointment, Map.of());
        relay.publishWaiting();

        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            assertThat(retentionOf(APPOINTMENTS, admin)).isEqualTo("-1");
            assertThat(admin.describeTopics(List.of(APPOINTMENTS))
                            .allTopicNames()
                            .get()
                            .get(APPOINTMENTS)
                            .partitions())
                    .hasSize(6);
        }
    }

    @Test
    void aTopicOfTheServicesOwnIsEmptiedAfterAWeek() throws Exception {
        store(STEPS, "step.done", appointment, Map.of());
        relay.publishWaiting();

        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            assertThat(retentionOf(STEPS, admin)).isEqualTo("604800000");
        }
    }

    private static String retentionOf(String name, Admin admin) throws Exception {
        ConfigResource topic = new ConfigResource(ConfigResource.Type.TOPIC, name);
        return admin.describeConfigs(List.of(topic))
                .all()
                .get()
                .get(topic)
                .get("retention.ms")
                .value();
    }

    private UUID store(String topic, String type, UUID subject, Object data) {
        return transaction.execute(tx -> outbox.add(topic, type, subject, data));
    }

    /** Reads the topic from its start, as a new reader would, until it has seen enough facts about the record. */
    private static List<ConsumerRecord<String, String>> published(String topic, UUID subject, int expected) {
        Map<String, Object> settings = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, UUID.randomUUID().toString(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        long end = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                        settings, new StringDeserializer(), new StringDeserializer())
                .createConsumer()) {
            consumer.subscribe(List.of(topic));
            while (found.size() < expected && System.nanoTime() < end) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> {
                    if (subject.toString().equals(message.key())) {
                        found.add(message);
                    }
                });
            }
        }
        return found;
    }

    private int waiting() {
        return jdbc.sql("SELECT count(*) FROM outbox_event")
                .query(Integer.class)
                .single();
    }
}
