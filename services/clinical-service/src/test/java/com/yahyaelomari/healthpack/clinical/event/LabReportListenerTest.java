package com.yahyaelomari.healthpack.clinical.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.domain.LabOutcome;
import com.yahyaelomari.healthpack.clinical.domain.LabReport;
import com.yahyaelomari.healthpack.clinical.exception.LabServiceUnavailableException;
import com.yahyaelomari.healthpack.clinical.grpc.LabClient;
import com.yahyaelomari.healthpack.clinical.grpc.ReportedTest;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.clinical.repository.LabReportRepository;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Facts from a real Kafka. The examples are the ones that lab-service, which publishes them, is tested with. */
@SpringBootTest(
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.consumer.properties.metadata.max.age.ms=500", // how often it looks for the topic
        })
@DirtiesContext // otherwise it goes on reading next to the tests that follow
@ExtendWith(OutputCaptureExtension.class)
class LabReportListenerTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    static {
        KAFKA.start();
    }

    private static final String EXAMPLE_VISIT = "ffffffff-0000-4000-8000-000000000001";
    private static final ReportedTest PANEL = new ReportedTest("24321-2", "Basic metabolic panel", LabOutcome.CRITICAL);

    private final DefaultKafkaProducerFactory<String, String> producers = new DefaultKafkaProducerFactory<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringSerializer(), new StringSerializer());
    private final KafkaTemplate<String, String> kafka = new KafkaTemplate<>(producers);

    @Autowired
    private LabReportRepository reports;

    @Autowired
    private EncounterRepository encounters;

    @MockitoBean
    private LabClient lab;

    private Encounter visit;
    private List<String> examples;

    @BeforeEach
    void aVisitWithAnOrder() throws IOException {
        visit = encounters.saveAndFlush(Encounter.builder()
                .patientId(UUID.randomUUID())
                .practitionerId(UUID.randomUUID())
                .type(EncounterType.AMBULATORY)
                .startedAt(Instant.parse("2026-01-12T09:00:00Z"))
                .build());
        examples = JsonMapper.shared()
                .readTree(new ClassPathResource("events/lab-orders.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .map(JsonNode::toString)
                .map(fact -> fact.replace(EXAMPLE_VISIT, visit.getId().toString()))
                .toList();
    }

    @AfterEach
    void leaveNothingBehind() {
        reports.deleteAll();
        encounters.delete(visit);
        producers.destroy();
    }

    @Test
    void whenResultsAreThereTheTimelineGetsOneLine() {
        when(lab.reportOf(any())).thenReturn(Optional.of(PANEL));

        examples.forEach(this::send); // placed, cancelled, placed, and the results of the second order
        send(examples.getLast());
        UUID last = sendLast();

        assertThat(reports.findAll())
                .extracting(report -> report.getLabOrderId().toString())
                .containsExactlyInAnyOrder("12121212-0000-4000-8000-000000000002", last.toString());
        LabReport report = reports.findById(UUID.fromString("12121212-0000-4000-8000-000000000002"))
                .orElseThrow();
        assertThat(report.getEncounterId()).isEqualTo(visit.getId());
        assertThat(report.getCode()).isEqualTo("24321-2");
        assertThat(report.getDisplay()).isEqualTo("Basic metabolic panel");
        assertThat(report.getOutcome()).isEqualTo(LabOutcome.CRITICAL);
        assertThat(report.getReportedAt()).isEqualTo(Instant.parse("2099-01-11T15:30:00Z"));
    }

    @Test
    void whileLabServiceIsDownTheFactIsNotSkipped() {
        when(lab.reportOf(any()))
                .thenThrow(new LabServiceUnavailableException(mock(Exception.class)))
                .thenReturn(Optional.of(PANEL));

        send(examples.getLast());

        await().atMost(Duration.ofSeconds(30)).until(() -> reports.count() == 1);
    }

    @Test
    void anUnknownVisitOrOrderDoesNotHoldUpTheOthers(CapturedOutput log) {
        UUID unknownOrder = UUID.randomUUID();
        when(lab.reportOf(any())).thenReturn(Optional.of(PANEL));
        when(lab.reportOf(unknownOrder)).thenReturn(Optional.empty());

        send(finalized(UUID.randomUUID()).replace(visit.getId().toString(), EXAMPLE_VISIT));
        send(finalized(unknownOrder));
        sendLast();

        assertThat(reports.count()).isOne();
        assertThat(log)
                .contains("of visit " + EXAMPLE_VISIT + " is not in the timeline: the visit is unknown")
                .contains("lab order " + unknownOrder + " of visit " + visit.getId()
                        + " is not in the timeline: the order is unknown");
    }

    /** Sends one more and waits for it. All have the same key, so the ones before it are done then. */
    private UUID sendLast() {
        UUID order = UUID.randomUUID();
        send(finalized(order));
        await().atMost(Duration.ofSeconds(30)).until(() -> reports.existsById(order));
        return order;
    }

    private String finalized(UUID order) {
        return examples.getLast().replace("12121212-0000-4000-8000-000000000002", order.toString());
    }

    private void send(String fact) {
        kafka.send("healthpack.lab-orders", "one record", fact).join();
    }
}
