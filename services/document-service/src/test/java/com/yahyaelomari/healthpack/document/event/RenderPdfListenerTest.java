package com.yahyaelomari.healthpack.document.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.document.config.RabbitConfig;
import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.domain.JobStatus;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.document.grpc.PatientClient;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.RabbitMQContainer;

/** The queue pdf.render with a real RabbitMQ, which also does the waiting between two tries. */
@SpringBootTest(properties = "healthpack.document.retry-delays=50ms,100ms,150ms")
@ExtendWith(OutputCaptureExtension.class)
class RenderPdfListenerTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");

    static {
        RABBIT.start();
    }

    private static final Optional<PatientName> NAME = Optional.of(new PatientName("Pat Jones", "P-2026-000001"));

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private DocumentJobRepository jobs;

    @Autowired
    private StoredDocumentRepository documents;

    @MockitoBean
    private PatientClient patients;

    @AfterEach
    void leaveNothingBehind() {
        documents.deleteAll();
        jobs.deleteAll();
    }

    @Test
    void theAgreedExampleIsUnderstoodAndTheDocumentMade() throws IOException {
        when(patients.nameOf(any())).thenReturn(NAME);
        String example = new ClassPathResource("messages/pdf-render.json").getContentAsString(StandardCharsets.UTF_8);

        send(example);

        DocumentJob job =
                waitFor("appointment-confirmation:dddddddd-0000-4000-8000-000000000007:1", JobStatus.COMPLETE);
        assertThat(job.getPatientId()).hasToString("bbbbbbbb-0000-4000-8000-000000000001");
        assertThat(job.getCorrelationId()).isEqualTo("web-app-0001");
        assertThat(documents.findByJobId(job.getId())).isPresent();
    }

    @Test
    void aCommandThatFailsWaitsAndIsTriedAgain() {
        when(patients.nameOf(any()))
                .thenThrow(new PatientServiceUnavailableException(null))
                .thenThrow(new PatientServiceUnavailableException(null))
                .thenReturn(NAME);

        send(command("confirmation:1"));

        assertThat(waitFor("confirmation:1", JobStatus.COMPLETE).getAttempts()).isEqualTo(3);
        assertThat(rabbit.receive(RabbitConfig.DEAD, 200)).isNull();
    }

    @Test
    void afterTheFourthFailureItIsPutAsideAndTheJobSaysSo(CapturedOutput log) {
        when(patients.nameOf(any())).thenThrow(new PatientServiceUnavailableException(null));

        send(command("confirmation:2"));

        assertThat(nextDead()).isEqualTo(command("confirmation:2"));
        assertThat(waitFor("confirmation:2", JobStatus.FAILED).getAttempts()).isEqualTo(4);
        assertThat(log).contains("goes to pdf.render.dead").doesNotContain("Jamie");
    }

    @Test
    void whatCanNeverWorkIsPutAsideAtOnce(CapturedOutput log) {
        when(patients.nameOf(any())).thenReturn(Optional.empty());
        send(command("confirmation:3"));
        assertThat(nextDead()).isEqualTo(command("confirmation:3"));
        assertThat(waitFor("confirmation:3", JobStatus.FAILED).getAttempts()).isEqualTo(1);

        when(patients.nameOf(any())).thenReturn(NAME);
        String withoutTime = command("confirmation:4").replace("startsAt", "sometime");
        send(withoutTime);
        assertThat(nextDead()).isEqualTo(withoutTime);
        assertThat(waitFor("confirmation:4", JobStatus.FAILED).getAttempts()).isEqualTo(1);

        send("this is not JSON");
        assertThat(nextDead()).isEqualTo("this is not JSON");
        assertThat(log).doesNotContain("Jamie", "this is not JSON");
    }

    private DocumentJob waitFor(String key, JobStatus status) {
        return await().atMost(Duration.ofSeconds(20))
                .until(
                        () -> jobs.findByIdempotencyKey(key),
                        job -> job.filter(found -> found.getStatus() == status).isPresent())
                .orElseThrow();
    }

    private String nextDead() {
        Message dead = rabbit.receive(RabbitConfig.DEAD, 20_000);
        assertThat(dead).isNotNull();
        return new String(dead.getBody(), StandardCharsets.UTF_8);
    }

    private void send(String json) {
        rabbit.send(
                RabbitConfig.RENDER,
                MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                        .setMessageId(UUID.randomUUID().toString())
                        .setHeader(CorrelationId.HEADER, "web-app-0001")
                        .build());
    }

    private static String command(String key) {
        return """
                {"idempotencyKey":"%s","type":"APPOINTMENT_CONFIRMATION","patientId":"bbbbbbbb-0000-4000-8000-000000000001",
                "content":{"practitioner":"Dr. Jamie Doe","startsAt":"2099-01-05T09:00:00Z",
                "endsAt":"2099-01-05T09:30:00Z","timeZone":"Europe/Paris"}}""".formatted(key);
    }
}
