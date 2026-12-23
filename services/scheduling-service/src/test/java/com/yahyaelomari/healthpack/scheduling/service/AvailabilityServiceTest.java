package com.yahyaelomari.healthpack.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.scheduling.api.dto.SetAvailabilityRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.WorkingHours;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.exception.OverlappingHoursException;
import com.yahyaelomari.healthpack.scheduling.exception.PractitionerNotFoundException;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/** Against the real database, with the clock stopped on Monday 5 January 2099 at 9:45. */
@DataJpaTest
@Import(AvailabilityService.class)
class AvailabilityServiceTest extends AbstractIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2099, 1, 5);

    @TestConfiguration
    static class StoppedClock {
        @Bean
        Clock clinicClock() {
            return Clock.fixed(Instant.parse("2099-01-05T09:45:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private AvailabilityService availabilityService;

    @Autowired
    private PractitionerRepository practitioners;

    @Autowired
    private AppointmentRepository appointments;

    private UUID practitionerId;

    @BeforeEach
    void aPractitionerWorkingMondayMornings() {
        practitionerId = practitioners
                .saveAndFlush(Practitioner.builder()
                        .npi(UUID.randomUUID().toString().substring(0, 20))
                        .fullName("Dr. Invented")
                        .specialty(Specialty.CARDIOLOGY)
                        .build())
                .getId();
        setHours(hours(DayOfWeek.MONDAY, "09:00", "11:00"));
    }

    @Test
    void slotsThatHaveStartedAreNotFreeAnyMore() {
        assertThat(freeSlots(MONDAY, 1)).containsExactly(slot("2099-01-05T10:00:00Z"), slot("2099-01-05T10:30:00Z"));
    }

    @Test
    void aBookedSlotIsNotFreeUntilItIsCancelled() {
        Appointment booked = appointments.saveAndFlush(Appointment.builder()
                .practitionerId(practitionerId)
                .patientId(UUID.randomUUID())
                .slotStart(Instant.parse("2099-01-05T10:00:00Z"))
                .slotEnd(Instant.parse("2099-01-05T10:30:00Z"))
                .build());
        assertThat(freeSlots(MONDAY, 1)).containsExactly(slot("2099-01-05T10:30:00Z"));

        booked.cancel("invented reason");
        appointments.saveAndFlush(booked);
        assertThat(freeSlots(MONDAY, 1)).hasSize(2);
    }

    @Test
    void aWeekCoversTheDaysAskedForAndNoMore() {
        assertThat(freeSlots(MONDAY, 7)).hasSize(2);
        assertThat(freeSlots(MONDAY, 8)).hasSize(6);
    }

    @Test
    void thePastAndTheFarFutureHaveNoSlots() {
        assertThat(freeSlots(LocalDate.MIN, 31)).isEmpty();
        assertThat(freeSlots(LocalDate.MAX, 31)).isEmpty();
    }

    @Test
    void newHoursReplaceTheOldOnes() {
        setHours(hours(DayOfWeek.FRIDAY, "14:00", "15:00"), hours(DayOfWeek.MONDAY, "09:00", "12:00"));

        assertThat(availabilityService.findHours(practitionerId))
                .containsExactly(hours(DayOfWeek.MONDAY, "09:00", "12:00"), hours(DayOfWeek.FRIDAY, "14:00", "15:00"));
    }

    @Test
    void hoursThatTouchAreFineAndHoursThatOverlapAreRefused() {
        setHours(hours(DayOfWeek.MONDAY, "09:00", "12:00"), hours(DayOfWeek.MONDAY, "12:00", "13:00"));

        assertThatThrownBy(() ->
                        setHours(hours(DayOfWeek.MONDAY, "09:00", "12:00"), hours(DayOfWeek.MONDAY, "11:30", "13:00")))
                .isInstanceOf(OverlappingHoursException.class);
    }

    @Test
    void onlyAWholeSlotInTheHoursIsOffered() {
        assertThat(availabilityService.isOffered(practitionerId, slot("2099-01-05T10:00:00Z")))
                .isTrue();
        assertThat(availabilityService.isOffered(practitionerId, slot("2099-01-05T10:10:00Z")))
                .as("between two slots")
                .isFalse();
        assertThat(availabilityService.isOffered(practitionerId, slot("2099-01-05T09:30:00Z")))
                .as("already started")
                .isFalse();
        assertThat(availabilityService.isOffered(practitionerId, slot("2099-01-06T10:00:00Z")))
                .as("a day off")
                .isFalse();
        assertThat(availabilityService.isOffered(practitionerId, new Slot(Instant.MAX.minusSeconds(1), Instant.MAX)))
                .as("beyond the horizon")
                .isFalse();
    }

    @Test
    void anUnknownPractitionerIsNotAnEmptyWeek() {
        UUID unknown = UUID.randomUUID();

        assertThatThrownBy(() -> availabilityService.findFreeSlots(unknown, MONDAY, 1))
                .isInstanceOf(PractitionerNotFoundException.class);
        assertThatThrownBy(() -> availabilityService.isOffered(unknown, slot("2099-01-05T10:00:00Z")))
                .isInstanceOf(PractitionerNotFoundException.class);
    }

    private void setHours(WorkingHours... hours) {
        availabilityService.replaceHours(practitionerId, new SetAvailabilityRequest(List.of(hours)));
    }

    private List<Slot> freeSlots(LocalDate from, int days) {
        return availabilityService.findFreeSlots(practitionerId, from, days);
    }

    private static WorkingHours hours(DayOfWeek day, String from, String to) {
        return new WorkingHours(day, LocalTime.parse(from), LocalTime.parse(to), 30);
    }

    private static Slot slot(String start) {
        Instant from = Instant.parse(start);
        return new Slot(from, from.plusSeconds(1800));
    }
}
