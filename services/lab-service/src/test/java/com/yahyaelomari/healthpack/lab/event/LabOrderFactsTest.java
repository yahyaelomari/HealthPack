package com.yahyaelomari.healthpack.lab.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.lab.api.dto.LabOrderResponse;
import com.yahyaelomari.healthpack.lab.api.dto.PlaceLabOrderRequest;
import com.yahyaelomari.healthpack.lab.domain.Priority;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.service.LabOrderService;
import com.yahyaelomari.healthpack.lab.service.LabReportService;
import com.yahyaelomari.healthpack.lab.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.lab.support.Messages;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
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
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** From a change in the service to the topic in a real Kafka, compared with the example that the readers' tests use. */
@SpringBootTest(properties = {"healthpack.scheduled-jobs.enabled=true", "healthpack.outbox.interval=100ms"})
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class LabOrderFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");

    static {
        KAFKA.start();
    }

    private final JsonMapper json = JsonMapper.shared();

    @Autowired
    private LabOrderService labOrders;

    @Autowired
    private LabReportService labReports;

    @Autowired
    private LabOrderRepository repository;

    @MockitoBean
    private VisitLookup visits;

    @MockitoBean
    private CodeLookup codes;

    @AfterEach
    void leaveNothingBehind() {
        SecurityContextHolder.clearContext();
        repository.deleteAll();
    }

    @Test
    void readersSeeEverythingThatHappenedToAnOrderInOrder() throws IOException {
        List<JsonNode> example = json.readTree(
                        new ClassPathResource("events/lab-orders.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
        JsonNode ids = example.getFirst().get("data");
        logIn(example.getFirst().get("actor").asString());
        when(visits.requireOpen(any()))
                .thenReturn(EncounterSummary.newBuilder()
                        .setPatientId(ids.get("patientId").asString())
                        .setPractitionerId(ids.get("practitionerId").asString())
                        .build());
        when(codes.require(anySet(), any())).thenReturn(new CodedConcept("58410-2", "CBC panel", null));

        when(codes.find(anySet(), anyCollection()))
                .thenReturn(Map.of(
                        "2823-3", new CodedConcept("2823-3", "Potassium", null),
                        "2345-7", new CodedConcept("2345-7", "Glucose", null)));

        LabOrderResponse cancelled = place(ids);
        labOrders.cancel(cancelled.id(), "a private reason");
        LabOrderResponse answered = place(ids);
        logIn(example.getLast().get("actor").asString());
        UUID patient = UUID.fromString(ids.get("patientId").asString());
        labReports.receive("laboratory", Messages.results(UUID.randomUUID().toString(), patient, answered.id()));

        List<JsonNode> aboutCancelled = publishedAbout(cancelled.id(), 2);
        List<JsonNode> aboutAnswered = publishedAbout(answered.id(), 2);
        assertThat(withoutWhatIsNewInEveryRun(aboutCancelled))
                .isEqualTo(withoutWhatIsNewInEveryRun(example.subList(0, 2)));
        assertThat(withoutWhatIsNewInEveryRun(aboutAnswered))
                .isEqualTo(withoutWhatIsNewInEveryRun(example.subList(2, 4)));
        assertThat(aboutCancelled + " " + aboutAnswered)
                .doesNotContain("58410-2", "CBC", "private reason", "2823-3", "4.1");
    }

    private LabOrderResponse place(JsonNode ids) {
        return labOrders.place(new PlaceLabOrderRequest(
                UUID.fromString(ids.get("encounterId").asString()), "58410-2", Priority.ROUTINE));
    }

    private static List<JsonNode> withoutWhatIsNewInEveryRun(List<JsonNode> facts) {
        return facts.stream()
                .map(fact -> (JsonNode)
                        ((ObjectNode) fact.deepCopy()).without(List.of("id", "time", "correlationid", "subject")))
                .toList();
    }

    private static void logIn(String subject) {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(subject)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    }

    /** The other tests share the database, so their facts are published too. */
    private List<JsonNode> publishedAbout(UUID order, int expected) {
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
            consumer.subscribe(List.of(LabOrderFacts.TOPIC));
            while (found.size() < expected && System.nanoTime() < end) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> {
                    JsonNode fact = json.readTree(message.value());
                    if (order.toString().equals(fact.get("subject").asString())) {
                        found.add(fact);
                    }
                });
            }
        }
        return found;
    }
}
