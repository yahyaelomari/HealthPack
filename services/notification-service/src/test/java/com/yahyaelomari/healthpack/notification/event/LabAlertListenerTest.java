package com.yahyaelomari.healthpack.notification.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.exception.AlreadyAcceptedException;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import com.yahyaelomari.healthpack.notification.service.NotificationIntake;
import com.yahyaelomari.healthpack.notification.support.AbstractIntegrationTest;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

/** Alerts from a real Kafka. The example is the one that lab-service, which publishes them, is tested with. */
@SpringBootTest(
        properties = {
            "healthpack.scheduled-jobs.enabled=false", // the requests stay as they arrived
            "spring.rabbitmq.listener.simple.auto-startup=false",
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.consumer.properties.metadata.max.age.ms=500", // how often it looks for the topic
        })
@DirtiesContext // otherwise it goes on reading next to the tests that follow
@ExtendWith(OutputCaptureExtension.class)
class LabAlertListenerTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    static {
        KAFKA.start();
    }

    private static final String EXAMPLE_ORDER = "12121212-0000-4000-8000-000000000002";

    private final DefaultKafkaProducerFactory<String, String> producers = new DefaultKafkaProducerFactory<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringSerializer(), new StringSerializer());
    private final KafkaTemplate<String, String> kafka = new KafkaTemplate<>(producers);

    @Autowired
    private NotificationRequestRepository requests;

    @MockitoSpyBean
    private NotificationIntake intake;

    private String example;

    /** After this it has nothing left to read: Mockito can't change a spy while another thread is calling it. */
    @BeforeEach
    void theServiceHasFoundTheTopicAndWaits() throws IOException {
        example = JsonMapper.shared()
                .readTree(new ClassPathResource("events/lab-alerts.json").getContentAsString(StandardCharsets.UTF_8))
                .get(0)
                .toString();
        sendLast();
        requests.deleteAll();
    }

    @AfterEach
    void leaveNothingBehind() {
        requests.deleteAll(); // committed rows would show up in the other tests
        producers.destroy();
    }

    @Test
    void theAgreedExampleBecomesOneMessageForWhoeverOrderedTheTest() {
        send(example);
        send(example);
        // Another dangerous value of the same order
        send(example.replace("eeeeeeee-0000", "eeeeeeee-0001"));
        sendLast();

        assertThat(requests.findAll()).hasSize(2);
        NotificationRequest stored = stored(EXAMPLE_ORDER);
        assertThat(stored.getRecipientType()).isEqualTo(RecipientType.PRACTITIONER);
        assertThat(stored.getRecipientId()).hasToString("cccccccc-0000-4000-8000-000000000001");
        assertThat(stored.getTemplate()).isEqualTo(NotificationTemplate.LAB_RESULT_CRITICAL);
        assertThat(stored.getPriority()).isEqualTo(Priority.CRITICAL);
        assertThat(stored.getVariables()).containsExactly(Map.entry("labOrder", EXAMPLE_ORDER));
        assertThat(stored.getExpiresAt()).isEqualTo(Instant.parse("2099-01-12T15:30:00Z"));
        assertThat(stored.getCorrelationId()).isEqualTo("laboratory-0054");
    }

    @Test
    void whatIsNoAlertHoldsUpNothingAndItsContentIsNotLogged(CapturedOutput log) {
        send("this is not JSON");
        send(example.replace("practitionerId", "somebodyElse"));
        send(example.replace(EXAMPLE_ORDER, "potassium 6.9"));
        send(example.replace("lab-result.critical", "lab-result.read"));
        sendLast();

        assertThat(requests.count()).isOne();
        assertThat(log.getOut().split("of healthpack.lab-alerts is skipped", -1))
                .hasSize(4);
        assertThat(log).doesNotContain("this is not JSON", "somebodyElse", "potassium 6.9");
    }

    @Test
    void anAlertIsNotSkippedWhenTheDatabaseFails() {
        doThrow(new TransientDataAccessResourceException("the database is restarting"))
                .doCallRealMethod()
                .when(intake)
                .accept(any());

        send(example);
        sendLast();

        assertThat(stored(EXAMPLE_ORDER)).isNotNull();
    }

    @Test
    void losingToAnotherCopyOfTheSameAlertIsNotAFailure(CapturedOutput log) {
        doThrow(new AlreadyAcceptedException("lab-result-critical:" + EXAMPLE_ORDER, null))
                .doCallRealMethod()
                .when(intake)
                .accept(any());

        send(example);
        sendLast();

        assertThat(requests.count()).isOne();
        assertThat(log).doesNotContain("could not be handled");
    }

    /** Sends an alert of its own and waits for it. All have the same key, so the ones before it are done then. */
    private void sendLast() {
        String order = UUID.randomUUID().toString();
        send(example.replace(EXAMPLE_ORDER, order));
        await().atMost(Duration.ofSeconds(30)).until(() -> stored(order) != null);
    }

    private NotificationRequest stored(String order) {
        List<NotificationRequest> found = requests.findAll().stream()
                .filter(request -> request.getDedupeKey().equals("lab-result-critical:" + order))
                .toList();
        return found.isEmpty() ? null : found.getFirst();
    }

    private void send(String alert) {
        kafka.send("healthpack.lab-alerts", "one record", alert).join();
    }
}
