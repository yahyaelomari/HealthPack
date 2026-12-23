package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.notification.domain.DeliveryAttempt;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import com.yahyaelomari.healthpack.notification.grpc.PatientClient;
import com.yahyaelomari.healthpack.notification.repository.DeliveryAttemptRepository;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import com.yahyaelomari.healthpack.notification.support.AbstractIntegrationTest;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;

/** From a stored request to an email in a real mail server, with the job run by hand. */
@SpringBootTest(
        properties = {
            "healthpack.scheduled-jobs.enabled=false",
            "spring.rabbitmq.listener.simple.auto-startup=false",
            "healthpack.notification.defaults.quiet-start=00:00", // the same start and end: no quiet hours
            "healthpack.notification.defaults.quiet-end=00:00"
        })
class DeliveryJobTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    private static final GenericContainer<?> MAILPIT =
            new GenericContainer<>("axllent/mailpit:v1.27").withExposedPorts(1025, 8025);

    @Autowired
    private DeliveryJob job;

    @Autowired
    private NotificationRequestRepository requests;

    @Autowired
    private DeliveryAttemptRepository attempts;

    @MockitoBean
    private PatientClient patients;

    @DynamicPropertySource
    static void mailServer(DynamicPropertyRegistry properties) {
        MAILPIT.start();
        properties.add("spring.mail.host", MAILPIT::getHost);
        properties.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
    }

    @AfterEach
    void leaveNothingBehind() {
        requests.deleteAll(); // committed rows would show up in the other tests
    }

    @Test
    void whatIsDueArrivesOnceAndOneFailureDoesNotStopTheRest() {
        when(patients.contactOf(any())).thenReturn(Optional.of(new Contact("pat@example.com", null, false)));
        NotificationRequest broken = save("1", Instant.now().minusSeconds(60), "yesterday");
        NotificationRequest due = save("2", Instant.now().minusSeconds(30), "2099-01-05T09:00:00Z");
        NotificationRequest later = save("3", Instant.now().plusSeconds(3600), "2099-01-05T09:00:00Z");

        job.sendDue();
        job.sendDue(); // finds nothing more to do

        assertThat(statusOf(due)).isEqualTo(NotificationStatus.SENT);
        assertThat(statusOf(later)).isEqualTo(NotificationStatus.PENDING);
        assertThat(statusOf(broken)).isEqualTo(NotificationStatus.PENDING);
        assertThat(attempts.findByRequestIdOrderByAttemptedAt(broken.getId()))
                .extracting(DeliveryAttempt::getProblem)
                .containsExactly("DateTimeParseException");
        assertThat(attempts.findByRequestIdOrderByAttemptedAt(due.getId()))
                .extracting(DeliveryAttempt::isSuccessful)
                .containsExactly(true);

        JsonNode inbox = mailpit("/api/v1/messages");
        assertThat(inbox.path("total").asInt()).isEqualTo(1);
        JsonNode email = mailpit(
                "/api/v1/message/" + inbox.path("messages").path(0).path("ID").asString());
        assertThat(email.path("To").path(0).path("Address").asString()).isEqualTo("pat@example.com");
        assertThat(email.path("From").path("Name").asString()).isEqualTo("HealthPack");
        assertThat(email.path("MessageID").asString()).isEqualTo(due.getId() + "@healthpack.test");
        assertThat(email.path("Subject").asString()).isEqualTo("Your appointment is booked");
        assertThat(email.path("Text").asString()).contains("Dr. Jamie Doe");
        assertThat(email.path("HTML").asString()).contains("Dr. Jamie Doe");
    }

    private NotificationRequest save(String key, Instant dueAt, String startsAt) {
        return requests.save(NotificationRequest.builder()
                .dedupeKey("appointment-booked:" + key)
                .recipientType(RecipientType.PATIENT)
                .recipientId(UUID.randomUUID())
                .template(NotificationTemplate.APPOINTMENT_BOOKED)
                .priority(Priority.ROUTINE)
                .variables(Map.of("practitioner", "Dr. Jamie Doe", "startsAt", startsAt, "timeZone", "Europe/Paris"))
                .acceptedAt(dueAt)
                .build());
    }

    private NotificationStatus statusOf(NotificationRequest request) {
        return requests.findById(request.getId()).orElseThrow().getStatus();
    }

    private static JsonNode mailpit(String path) {
        return RestClient.create("http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(8025))
                .get()
                .uri(path)
                .retrieve()
                .body(JsonNode.class);
    }
}
