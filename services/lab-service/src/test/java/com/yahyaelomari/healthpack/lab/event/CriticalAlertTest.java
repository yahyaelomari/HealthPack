package com.yahyaelomari.healthpack.lab.event;

import static com.yahyaelomari.healthpack.lab.support.Broker.publishedAbout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.Priority;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.service.LabReportService;
import com.yahyaelomari.healthpack.lab.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.lab.support.Broker;
import com.yahyaelomari.healthpack.lab.support.Messages;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.streams.KafkaStreams;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;

/** From a laboratory's message to the alert in a real Kafka. AlertTopologyTest has the rules for repeats. */
@SpringBootTest(
        properties = {
            "healthpack.scheduled-jobs.enabled=true",
            "healthpack.outbox.interval=100ms",
            "healthpack.lab.critical-value.check-interval=500ms",
        })
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class CriticalAlertTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private LabReportService labReports;

    @Autowired
    private LabOrderRepository orders;

    @Autowired
    private StreamsBuilderFactoryBean stream;

    @MockitoBean
    private CodeLookup codes;

    @BeforeEach
    void theseTestsExist() {
        when(codes.find(anySet(), anyCollection()))
                .thenReturn(Map.of(
                        "2823-3", new CodedConcept("2823-3", "Potassium", null),
                        "2345-7", new CodedConcept("2345-7", "Glucose", null)));
    }

    @AfterEach
    void leaveNothingBehind() {
        orders.deleteAll();
    }

    @Test
    void aDangerousValueBecomesAnAlertAboutItsOrder() {
        LabOrder order = reportDangerousPotassium();

        List<JsonNode> alerts = publishedAbout(AlertTopology.ALERTS, order.getId(), 1);

        assertThat(alerts).singleElement().satisfies(alert -> {
            assertThat(alert.get("type").asString()).isEqualTo("lab-result.critical");
            assertThat(alert.get("data").propertyNames())
                    .containsExactlyInAnyOrder("patientId", "practitionerId", "encounterId");
            assertThat(alert.get("data").get("practitionerId").asString())
                    .isEqualTo(order.getPractitionerId().toString());
            assertThat(alert.toString()).doesNotContain("2823-3", "Potassium", "6.9", "CRITICAL_HIGH");
        });
    }

    @Test
    void everyPractitionerWhoOrderedTheTestHearsOfIt() {
        LabOrder first = reportDangerousPotassium();
        LabOrder second = reportDangerousPotassium();
        assertThat(second.getPatientId()).isEqualTo(first.getPatientId());

        assertThat(List.of(first, second))
                .allSatisfy(order -> assertThat(publishedAbout(AlertTopology.ALERTS, order.getId(), 1))
                        .singleElement()
                        .satisfies(alert -> assertThat(
                                        alert.get("data").get("practitionerId").asString())
                                .isEqualTo(order.getPractitionerId().toString())));
    }

    @Test
    void theStreamIsStartedAgainWhenItHasStopped() {
        await().atMost(Duration.ofSeconds(30)).until(this::isRunning);
        KafkaStreams stopped = stream.getKafkaStreams();
        stopped.close();

        LabOrder order = reportDangerousPotassium();

        assertThat(publishedAbout(AlertTopology.ALERTS, order.getId(), 1)).hasSize(1);
        assertThat(stream.getKafkaStreams()).isNotSameAs(stopped);
    }

    private boolean isRunning() {
        KafkaStreams current = stream.getKafkaStreams();
        return current != null && current.state() == KafkaStreams.State.RUNNING;
    }

    private LabOrder reportDangerousPotassium() {
        LabOrder order = orders.saveAndFlush(LabOrder.builder()
                .patientId(patient)
                .practitionerId(UUID.randomUUID())
                .encounterId(UUID.randomUUID())
                .code("24321-2")
                .display("Basic metabolic 2000 panel")
                .priority(Priority.STAT)
                .orderedAt(Instant.now())
                .build());
        String message = Messages.results(UUID.randomUUID().toString(), patient, order.getId());
        assertThat(labReports.receive("laboratory", message.replace("|4.1|", "|6.9|")))
                .contains("MSA|AA|");
        return order;
    }
}
