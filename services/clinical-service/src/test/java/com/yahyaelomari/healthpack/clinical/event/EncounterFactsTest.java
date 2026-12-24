package com.yahyaelomari.healthpack.clinical.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.clinical.api.dto.ConditionResponse;
import com.yahyaelomari.healthpack.clinical.api.dto.DiagnoseRequest;
import com.yahyaelomari.healthpack.clinical.api.dto.EncounterResponse;
import com.yahyaelomari.healthpack.clinical.api.dto.OpenEncounterRequest;
import com.yahyaelomari.healthpack.clinical.api.dto.RecordObservationRequest;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.exception.EncounterClosedException;
import com.yahyaelomari.healthpack.clinical.grpc.PatientClient;
import com.yahyaelomari.healthpack.clinical.grpc.PatientState;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.clinical.service.ConditionService;
import com.yahyaelomari.healthpack.clinical.service.EncounterService;
import com.yahyaelomari.healthpack.clinical.service.ObservationService;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** From a change in the service to the topic in a real Kafka, compared with the example that the readers' tests use. */
@SpringBootTest(properties = {"healthpack.scheduled-jobs.enabled=true", "healthpack.outbox.interval=100ms"})
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class EncounterFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    static {
        KAFKA.start();
    }

    private static final Instant START = Instant.parse("2026-01-11T14:00:00Z");

    private final JsonMapper json = JsonMapper.shared();
    private final UUID patientId = UUID.randomUUID();

    @Autowired
    private EncounterService encounters;

    @Autowired
    private ObservationService observations;

    @Autowired
    private ConditionService conditions;

    @Autowired
    private EncounterRepository repository;

    @Autowired
    private TransactionTemplate transaction;

    @MockitoBean
    private PatientClient patients;

    @MockitoBean
    private CodeLookup codes;

    @BeforeEach
    void thePatientAndTheCodesExist() {
        when(patients.stateOf(any())).thenReturn(PatientState.ACTIVE);
        when(codes.require(ConceptCategory.DIAGNOSIS, "I10")).thenReturn(new CodedConcept("I10", "Hypertension", null));
        when(codes.require(ConceptCategory.MEASUREMENT, "8867-4"))
                .thenReturn(new CodedConcept("8867-4", "Heart rate", "/min"));
    }

    @AfterEach
    void leaveNothingBehind() {
        SecurityContextHolder.clearContext();
        repository.deleteAll(repository.findAll().stream()
                .filter(encounter -> encounter.getPatientId().equals(patientId))
                .toList());
    }

    @Test
    void readersSeeEverythingThatHappenedInAVisitInOrder() throws IOException {
        List<JsonNode> example = json.readTree(
                        new ClassPathResource("events/encounters.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
        logIn(example.getFirst().get("actor").asString());
        EncounterResponse visit;
        EncounterResponse walkIn;
        try (MDC.MDCCloseable ignored = CorrelationId.open("web-app-0001")) {
            visit = open(UUID.randomUUID());
            observations.record(visit.id(), heartRate());
            ConditionResponse condition = conditions.diagnose(visit.id(), new DiagnoseRequest("I10", null, START));
            EncounterResponse finished = encounters.finish(visit.id(), START.plusSeconds(1800));
            assertThat(finished.version()).isEqualTo(visit.version() + 1);
            walkIn = open(null);
            encounters.cancel(walkIn.id(), "a private reason");
            conditions.resolve(condition.id());
        }

        List<JsonNode> facts = published(example.size());

        assertThat(factsAbout(visit.id().toString(), facts))
                .isEqualTo(factsAbout(example.getFirst().get("subject").asString(), example));
        assertThat(factsAbout(walkIn.id().toString(), facts))
                .isEqualTo(factsAbout(example.get(4).get("subject").asString(), example));
        assertThat(facts.toString()).doesNotContain("Heart rate", "beats/min", "I10", "Hypertension", "private reason");
    }

    @Test
    void nothingIsAddedToAVisitThatIsBeingClosedAtTheSameMoment() {
        EncounterResponse visit = open(null);
        List<CompletableFuture<?>> late = new ArrayList<>();

        transaction.executeWithoutResult(tx -> {
            encounters.finish(visit.id(), START.plusSeconds(1800));
            late.add(CompletableFuture.runAsync(() -> observations.record(visit.id(), heartRate())));
            late.add(CompletableFuture.runAsync(
                    () -> conditions.diagnose(visit.id(), new DiagnoseRequest("I10", null, START))));
            // Both have to wait and see how this ends
            assertThatThrownBy(() -> CompletableFuture.anyOf(late.toArray(CompletableFuture[]::new))
                            .get(500, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
        });

        assertThat(late)
                .allSatisfy(addition -> assertThatThrownBy(() -> addition.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(EncounterClosedException.class));
        assertThat(observations.findByEncounterId(visit.id())).isEmpty();
    }

    private EncounterResponse open(UUID appointmentId) {
        return encounters.open(new OpenEncounterRequest(
                patientId, UUID.randomUUID(), appointmentId, EncounterType.AMBULATORY, START, "a private reason"));
    }

    private static RecordObservationRequest heartRate() {
        return new RecordObservationRequest("8867-4", new BigDecimal("72"), "beats/min", START);
    }

    private static void logIn(String subject) {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(subject)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    }

    /** The IDs and times are new in every run. Which IDs there are, and everything else, has to be the same. */
    private List<JsonNode> factsAbout(String encounter, List<JsonNode> facts) {
        return facts.stream()
                .filter(fact -> encounter.equals(fact.get("subject").asString()))
                .map(fact -> {
                    ObjectNode copy = (ObjectNode) fact.deepCopy();
                    ObjectNode data = (ObjectNode) copy.get("data");
                    List.copyOf(data.propertyNames()).forEach(name -> data.put(name, "an ID"));
                    return (JsonNode) copy.without(List.of("id", "time", "correlationid", "subject"));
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
            consumer.subscribe(List.of(EncounterFacts.TOPIC));
            while (found.size() < expected && System.nanoTime() < end) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> {
                    JsonNode fact = json.readTree(message.value());
                    if (patientId.toString().equals(fact.at("/data/patientId").asString())) {
                        found.add(fact);
                    }
                });
            }
        }
        return found;
    }
}
