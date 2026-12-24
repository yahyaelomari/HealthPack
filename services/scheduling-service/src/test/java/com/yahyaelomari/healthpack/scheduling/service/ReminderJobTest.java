package com.yahyaelomari.healthpack.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.BookAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.RescheduleAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientClient;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientState;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHolds;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/** The job is run by hand, and the clock is set by hand. The messages stay in the outbox, where they are counted. */
@SpringBootTest
class ReminderJobTest extends AbstractIntegrationTest {

    private static final Instant START = Instant.parse("2099-01-05T09:00:00Z");
    private static final Instant TWO_DAYS_BEFORE = START.minus(Duration.ofDays(2));
    private static final Instant ONE_DAY_BEFORE = START.minus(Duration.ofDays(1));

    @Autowired
    private ReminderJob job;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private PractitionerRepository practitioners;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transaction;

    @MockitoBean
    private Clock clinicClock;

    @MockitoBean
    private PatientClient patients;

    @MockitoBean
    private AvailabilityService availability;

    @MockitoBean
    private SlotHolds slotHolds;

    private UUID practitionerId;

    @BeforeEach
    void aPractitionerWhoCanBeBooked() {
        practitionerId = practitioners
                .save(new Practitioner(
                        UUID.randomUUID().toString().substring(0, 10), "Dr. Jamie Doe", Specialty.values()[0]))
                .getId();
        when(patients.stateOf(any())).thenReturn(PatientState.ACTIVE);
        when(availability.isOffered(any(), any())).thenReturn(true);
        when(clinicClock.getZone()).thenReturn(ZoneOffset.UTC);
        itIs(TWO_DAYS_BEFORE);
    }

    @AfterEach
    void leaveNothingBehind() {
        appointments.deleteAll(); // committed rows would show up in the other tests
        practitioners.deleteById(practitionerId);
        jdbc.update("DELETE FROM outbox_message");
        jdbc.update("DELETE FROM outbox_event");
    }

    @Test
    void aPatientIsRemindedOnceADayAhead() {
        AppointmentResponse booked = book(START);

        itIs(ONE_DAY_BEFORE.minusSeconds(1));
        job.remindAll();
        assertThat(reminders()).isEmpty();

        itIs(ONE_DAY_BEFORE);
        job.remindAll();
        job.remindAll();
        assertThat(reminders()).containsExactly("2099-01-05T09:00:00Z");
        // Someone who opened the appointment before the reminder can still save their change
        assertThat(appointmentService.findById(booked.id()).version()).isEqualTo(booked.version());
    }

    @Test
    void theReminderFollowsTheAppointment() {
        AppointmentResponse moved = book(START);
        Instant dayLater = START.plus(Duration.ofDays(1));
        appointmentService.reschedule(
                moved.id(), new RescheduleAppointmentRequest(dayLater, dayLater.plusSeconds(1800)), moved.version());
        AppointmentResponse cancelled = book(START);
        appointmentService.cancel(cancelled.id(), "Feeling better");

        itIs(ONE_DAY_BEFORE);
        job.remindAll();
        assertThat(reminders()).isEmpty();

        itIs(START);
        job.remindAll();
        assertThat(reminders()).containsExactly("2099-01-06T09:00:00Z");
    }

    @Test
    void anAppointmentBookedAtShortNoticeNeedsNoReminder() {
        itIs(ONE_DAY_BEFORE.plusSeconds(60));
        book(START);

        itIs(START.minusSeconds(60));
        job.remindAll();

        assertThat(reminders()).isEmpty();
    }

    @Test
    void anAppointmentThatIsBeingChangedIsLeftForTheNextRun() {
        UUID id = book(START).id();
        itIs(ONE_DAY_BEFORE);

        transaction.executeWithoutResult(status -> {
            jdbc.queryForList("SELECT 1 FROM appointment WHERE id = ? FOR UPDATE", id);
            // From another thread, so that it has a transaction of its own. It must not wait for this one.
            CompletableFuture.runAsync(job::remindAll)
                    .orTimeout(5, TimeUnit.SECONDS)
                    .join();
        });
        assertThat(reminders()).isEmpty();

        job.remindAll();
        assertThat(reminders()).hasSize(1);
    }

    @Test
    void moreThanOneBatchIsHandledInOneRun() {
        for (int i = 0; i < 101; i++) {
            book(START.plusSeconds(1800L * i));
        }

        itIs(START.plus(Duration.ofDays(3)));
        job.remindAll();

        assertThat(reminders()).hasSize(101).doesNotHaveDuplicates();
    }

    private AppointmentResponse book(Instant start) {
        return appointmentService.book(
                new BookAppointmentRequest(practitionerId, UUID.randomUUID(), start, start.plusSeconds(1800), null),
                "me");
    }

    private void itIs(Instant now) {
        when(clinicClock.instant()).thenReturn(now);
    }

    /** The start of every appointment that somebody was reminded of. */
    private List<String> reminders() {
        return jdbc.queryForList(
                "SELECT data -> 'variables' ->> 'startsAt' FROM outbox_message WHERE type = 'appointment-reminder' ORDER BY 1",
                String.class);
    }
}
