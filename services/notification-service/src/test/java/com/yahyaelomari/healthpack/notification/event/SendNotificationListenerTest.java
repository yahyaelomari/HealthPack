package com.yahyaelomari.healthpack.notification.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.notification.config.RabbitConfig;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.exception.AlreadyAcceptedException;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import com.yahyaelomari.healthpack.notification.service.NotificationIntake;
import com.yahyaelomari.healthpack.notification.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.RabbitMQContainer;

/** The queue notify.send with a real RabbitMQ. */
@SpringBootTest(
        properties = {
            "healthpack.scheduled-jobs.enabled=false", // the requests stay as they arrived
            "spring.rabbitmq.listener.simple.retry.initial-interval=10ms",
            "spring.rabbitmq.listener.simple.retry.max-interval=100ms"
        })
@ExtendWith(OutputCaptureExtension.class)
class SendNotificationListenerTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");

    static {
        RABBIT.start();
    }

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private NotificationRequestRepository requests;

    @MockitoSpyBean
    private NotificationIntake intake;

    @AfterEach
    void leaveNothingBehind() {
        requests.deleteAll(); // committed rows would show up in the other tests
    }

    @Test
    void theAgreedExampleIsUnderstoodAndStored() throws IOException {
        String example = new ClassPathResource("messages/notify-send.json").getContentAsString(StandardCharsets.UTF_8);

        send(example, "web-app-0001");

        NotificationRequest stored = waitForRequests(1).getFirst();
        assertThat(stored.getTemplate()).isEqualTo(NotificationTemplate.APPOINTMENT_BOOKED);
        assertThat(stored.getRecipientId()).hasToString("bbbbbbbb-0000-4000-8000-000000000001");
        assertThat(stored.getVariables())
                .containsEntry("practitioner", "Dr. Jamie Doe")
                .hasSize(3);
        assertThat(stored.getExpiresAt()).isEqualTo(Instant.parse("2099-01-05T09:00:00Z"));
        assertThat(stored.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(stored.getCorrelationId()).isEqualTo("web-app-0001");
    }

    @Test
    void aCommandThatArrivesThreeTimesIsStoredOnce() {
        String again = command("appointment-booked:1");
        send(again, null);
        send(again, null);
        send(again, null);
        send(command("appointment-booked:2"), null); // the last one shows that the copies were handled

        assertThat(waitForRequests(2))
                .extracting(NotificationRequest::getDedupeKey)
                .containsExactlyInAnyOrder("appointment-booked:1", "appointment-booked:2");
        assertThat(rabbit.receive(RabbitConfig.DEAD, 200)).isNull();
    }

    @Test
    void anUnreadableCommandIsPutAsideAtOnceAndItsContentIsNotLogged(CapturedOutput log) {
        String unknown = command("appointment-booked:3").replace("APPOINTMENT_BOOKED", "BIRTHDAY_CARD");
        send(unknown, null);
        send("this is not JSON", null);
        send(command("appointment-booked:4"), null);

        assertThat(waitForRequests(1).getFirst().getDedupeKey()).isEqualTo("appointment-booked:4");
        assertThat(List.of(nextDead(), nextDead())).containsExactly(unknown, "this is not JSON");
        theIntakeWasCalled(1);
        assertThat(log).contains("goes to notify.send.dead").doesNotContain("BIRTHDAY_CARD", "this is not JSON");
    }

    @Test
    void aCommandThatKeepsFailingIsTriedFourTimesAndThenPutAside(CapturedOutput log) {
        String tooLong = command("k".repeat(201)); // the column takes 200
        send(tooLong, null);

        assertThat(nextDead()).isEqualTo(tooLong);
        theIntakeWasCalled(4);
        assertThat(requests.count()).isZero();
        assertThat(log).doesNotContain("kkkk");
    }

    @Test
    void losingToAnotherCopyOfTheSameCommandIsNotAFailure() {
        doThrow(new AlreadyAcceptedException("appointment-booked:5", null))
                .when(intake)
                .accept(any());
        send(command("appointment-booked:5"), null);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> theIntakeWasCalled(1));
        assertThat(rabbit.receive(RabbitConfig.DEAD, 500)).isNull();
        theIntakeWasCalled(1);
    }

    /** How often the service was asked to store something, the retries included. */
    private void theIntakeWasCalled(int times) {
        verify(intake, times(times)).accept(any());
    }

    private String nextDead() {
        return body(rabbit.receive(RabbitConfig.DEAD, 10_000));
    }

    private void send(String json, String correlationId) {
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .build();
        if (correlationId != null) {
            message.getMessageProperties().setHeader(CorrelationId.HEADER, correlationId);
        }
        rabbit.send(RabbitConfig.SEND, message);
    }

    private List<NotificationRequest> waitForRequests(int number) {
        await().atMost(Duration.ofSeconds(15)).until(() -> requests.count() >= number);
        return requests.findAll();
    }

    private static String command(String dedupeKey) {
        return """
                {"dedupeKey":"%s","recipientType":"PATIENT","recipientId":"%s","template":"APPOINTMENT_BOOKED",
                "variables":{"practitioner":"Dr. Jamie Doe","startsAt":"2099-01-05T09:00:00Z","timeZone":"UTC"}}""".formatted(dedupeKey, UUID.randomUUID());
    }

    private static String body(Message message) {
        return new String(message.getBody(), StandardCharsets.UTF_8);
    }
}
