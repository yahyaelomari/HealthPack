package com.yahyaelomari.healthpack.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.BookAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.RescheduleAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.exception.SlotUnavailableException;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientClient;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientState;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHolds;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What patients are told, from the booking to the queue in a real RabbitMQ. */
@SpringBootTest(
        properties = {
            "healthpack.scheduling.zone=Europe/Paris",
            "healthpack.scheduled-jobs.enabled=true",
            "healthpack.outbox.interval=100ms",
            "spring.kafka.bootstrap-servers=localhost:1", // nobody there: the facts have their own test
        })
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class PatientNoticesTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");

    static {
        RABBIT.start();
    }

    private static final Instant NINE = Instant.parse("2099-01-05T09:00:00Z");
    private static final Duration HALF_AN_HOUR = Duration.ofMinutes(30);

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private PractitionerRepository practitioners;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper json;

    @MockitoBean
    private PatientClient patients;

    @MockitoBean
    private AvailabilityService availability;

    @MockitoBean
    private SlotHolds slotHolds;

    private final UUID patientId = UUID.randomUUID();
    private UUID practitionerId;

    @TestConfiguration
    static class TheOtherServicesAreRunning {

        /** notification-service creates this queue; here nobody listens to it. */
        @Bean
        Queue notifySend() {
            return new Queue(PatientNotices.QUEUE);
        }

        /** The same for document-service. */
        @Bean
        Queue pdfRender() {
            return new Queue(ConfirmationPdf.QUEUE);
        }
    }

    @BeforeEach
    void aPractitionerWhoCanBeBooked() {
        // The jobs of an earlier test class may have been stopped halfway, and then their lock stays for minutes
        jdbc.update("UPDATE shedlock SET lock_until = locked_at");
        practitionerId = practitioners
                .save(new Practitioner(
                        UUID.randomUUID().toString().substring(0, 10), "Dr. Jamie Doe", Specialty.values()[0]))
                .getId();
        when(patients.stateOf(any())).thenReturn(PatientState.ACTIVE);
        when(availability.isOffered(any(), any())).thenReturn(true);
    }

    @AfterEach
    void leaveNothingBehind() {
        appointments.deleteAll(); // committed rows would show up in the other tests
        practitioners.deleteById(practitionerId);
        jdbc.update("DELETE FROM outbox_event");
    }

    @Test
    void thePatientHearsAboutEveryChangeInOrder() {
        AppointmentResponse booked = book(NINE);
        AppointmentResponse moved = appointmentService.reschedule(
                booked.id(),
                new RescheduleAppointmentRequest(NINE.plus(HALF_AN_HOUR), NINE.plus(HALF_AN_HOUR.multipliedBy(2))),
                booked.version());
        AppointmentResponse movedBack = appointmentService.reschedule(
                booked.id(), new RescheduleAppointmentRequest(NINE, NINE.plus(HALF_AN_HOUR)), moved.version());
        appointmentService.cancel(movedBack.id(), "the reason stays here");

        List<JsonNode> messages = List.of(next(), next(), next(), next());

        assertThat(messages)
                .extracting(message -> message.path("template").asString())
                .containsExactly(
                        "APPOINTMENT_BOOKED", "APPOINTMENT_MOVED", "APPOINTMENT_MOVED", "APPOINTMENT_CANCELLED");
        assertThat(messages)
                .extracting(
                        message -> message.path("variables").path("startsAt").asString())
                .containsExactly(
                        "2099-01-05T09:00:00Z", "2099-01-05T09:30:00Z", "2099-01-05T09:00:00Z", "2099-01-05T09:00:00Z");
        assertThat(messages)
                .extracting(message -> message.path("dedupeKey").asString())
                .doesNotHaveDuplicates();
        assertThat(messages).allSatisfy(message -> {
            assertThat(message.path("recipientId").asString()).isEqualTo(patientId.toString());
            assertThat(message.toString()).doesNotContain("the reason stays here");
        });
    }

    @Test
    void aConfirmedAppointmentGetsItsPaperAndANewOneWhenItMoves() {
        AppointmentResponse booked = book(NINE);
        appointmentService.reschedule(
                booked.id(), new RescheduleAppointmentRequest(NINE, NINE.plus(HALF_AN_HOUR)), booked.version());
        AppointmentResponse confirmed = appointmentService.confirm(booked.id());
        appointmentService.reschedule(
                booked.id(),
                new RescheduleAppointmentRequest(NINE.plus(HALF_AN_HOUR), NINE.plus(HALF_AN_HOUR.multipliedBy(2))),
                confirmed.version());

        List<JsonNode> papers = List.of(next(ConfirmationPdf.QUEUE), next(ConfirmationPdf.QUEUE));

        assertThat(papers)
                .extracting(paper -> paper.path("content").path("startsAt").asString())
                .containsExactly("2099-01-05T09:00:00Z", "2099-01-05T09:30:00Z");
        assertThat(papers)
                .extracting(paper -> paper.path("idempotencyKey").asString())
                .doesNotHaveDuplicates();
        assertThat(rabbit.receive(ConfirmationPdf.QUEUE, 300)).isNull();
        IntStream.range(0, 3).forEach(number -> next()); // booked and moved twice
    }

    @Test
    void aBookingThatFailsTellsNobody() {
        book(NINE);
        next();

        assertThatThrownBy(() -> book(NINE)).isInstanceOf(SlotUnavailableException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_message", Integer.class))
                .isZero();
        assertThat(rabbit.receive(PatientNotices.QUEUE, 300)).isNull();
    }

    private AppointmentResponse book(Instant start) {
        return appointmentService.book(
                new BookAppointmentRequest(
                        practitionerId, patientId, start, start.plus(HALF_AN_HOUR), "a private reason"),
                "me");
    }

    private JsonNode next() {
        return next(PatientNotices.QUEUE);
    }

    private JsonNode next(String queue) {
        Message message = rabbit.receive(queue, 10_000);
        assertThat(message).as("a message within ten seconds").isNotNull();
        return json.readTree(message.getBody());
    }
}
