package com.yahyaelomari.healthpack.billing.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.VisitType;
import com.yahyaelomari.healthpack.billing.grpc.Visit;
import com.yahyaelomari.healthpack.billing.grpc.VisitClient;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.billing.support.Broker;
import com.yahyaelomari.healthpack.common.encounter.VisitsUnavailableException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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

/** Facts from a real Kafka. The examples are the ones that clinical-service, which publishes them, is tested with. */
@SpringBootTest(
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.consumer.properties.metadata.max.age.ms=500", // how often it looks for the topic
        })
@DirtiesContext // otherwise it goes on reading next to the tests that follow
@ExtendWith(OutputCaptureExtension.class)
class FinishedVisitListenerTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    private static final Duration PATIENCE = Duration.ofSeconds(30);
    private static final String EXAMPLE_VISIT = "ffffffff-0000-4000-8000-000000000001";

    private final UUID patient = UUID.randomUUID();
    private final DefaultKafkaProducerFactory<String, String> producers = new DefaultKafkaProducerFactory<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringSerializer(), new StringSerializer());
    private final KafkaTemplate<String, String> kafka = new KafkaTemplate<>(producers);

    @Autowired
    private InvoiceRepository invoices;

    @MockitoBean
    private VisitClient visits;

    private List<JsonNode> examples;

    @BeforeEach
    void whatClinicalServicePublishes() throws IOException {
        examples = JsonMapper.shared()
                .readTree(new ClassPathResource("events/encounters.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
    }

    @AfterEach
    void leaveNothingBehind() {
        invoices.deleteAll();
        producers.destroy();
    }

    @Test
    void onlyAFinishedVisitGetsAnInvoiceAndOnlyOne() {
        when(visits.find(any())).thenReturn(Optional.of(new Visit(patient, VisitType.AMBULATORY)));

        // Two visits: one is started, finished and gets a resolved diagnosis later, the other is cancelled
        examples.forEach(fact -> send(fact.toString()));
        send(finished(EXAMPLE_VISIT));
        UUID last = sendLast();

        assertThat(invoices.findAll())
                .extracting(Invoice::getEncounterId, Invoice::getPatientId, Invoice::getStatus)
                .containsExactlyInAnyOrder(
                        tuple(UUID.fromString(EXAMPLE_VISIT), patient, InvoiceStatus.DRAFT),
                        tuple(last, patient, InvoiceStatus.DRAFT));
    }

    @Test
    void whileClinicalServiceIsDownTheFactIsNotSkipped() {
        UUID visit = UUID.randomUUID();
        when(visits.find(visit))
                .thenThrow(new VisitsUnavailableException(new IllegalStateException("down")))
                .thenReturn(Optional.of(new Visit(patient, VisitType.VIRTUAL)));

        send(finished(visit.toString()));

        await().atMost(PATIENCE).until(() -> invoices.existsByEncounterId(visit));
    }

    @Test
    void anUnknownVisitDoesNotHoldUpTheOthers(CapturedOutput log) {
        UUID unknown = UUID.randomUUID();
        when(visits.find(any())).thenReturn(Optional.of(new Visit(patient, VisitType.AMBULATORY)));
        when(visits.find(unknown)).thenReturn(Optional.empty());

        send(finished(unknown.toString()));
        sendLast();

        assertThat(invoices.count()).isOne();
        assertThat(log).contains("Visit " + unknown + " gets no invoice");
    }

    /** Sends one more and waits for it. All have the same key, so the ones before it are done then. */
    private UUID sendLast() {
        UUID visit = UUID.randomUUID();
        send(finished(visit.toString()));
        await().atMost(PATIENCE).until(() -> invoices.existsByEncounterId(visit));
        return visit;
    }

    private String finished(String visit) {
        return examples.stream()
                .filter(fact -> "encounter.finished".equals(fact.get("type").asString()))
                .findFirst()
                .orElseThrow()
                .toString()
                .replace(EXAMPLE_VISIT, visit);
    }

    private void send(String fact) {
        kafka.send("healthpack.encounters", "one record", fact).join();
    }
}
