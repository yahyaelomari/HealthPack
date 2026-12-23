package com.yahyaelomari.healthpack.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.scheduling.config.ReminderProperties;
import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.event.AppointmentFacts;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientClient;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHolds;
import com.yahyaelomari.healthpack.scheduling.mapper.AppointmentMapperImpl;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** The lists against the real database, for a clinic in Paris: one hour ahead of UTC in January. */
@DataJpaTest
@Import({AppointmentService.class, AppointmentMapperImpl.class})
@EnableConfigurationProperties(ReminderProperties.class)
class AppointmentListsTest extends AbstractIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2099, 1, 5);
    private static final Pageable IN_ORDER = PageRequest.of(0, 20, Sort.by("slotStart"));

    @TestConfiguration
    static class ParisClock {
        @Bean
        Clock clinicClock() {
            return Clock.fixed(Instant.parse("2099-01-05T08:00:00Z"), ZoneId.of("Europe/Paris"));
        }
    }

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private PractitionerRepository practitioners;

    @MockitoBean
    private PatientClient patientClient;

    @MockitoBean
    private AvailabilityService availabilityService;

    @MockitoBean
    private SlotHolds slotHolds;

    @MockitoBean
    private PatientNotices notices;

    @MockitoBean
    private ConfirmationPdf confirmationPdf;

    @MockitoBean
    private AppointmentFacts facts;

    private UUID practitionerId;
    private UUID patientId;

    @BeforeEach
    void setUp() {
        practitionerId = newPractitioner();
        patientId = UUID.randomUUID();
    }

    @Test
    void aDayRunsFromMidnightToMidnightAtTheClinic() {
        book(practitionerId, "2099-01-04T22:30:00Z"); // Sunday 23:30 in Paris
        book(practitionerId, "2099-01-04T23:00:00Z"); // Monday 0:00
        book(practitionerId, "2099-01-05T22:30:00Z"); // Monday 23:30
        book(practitionerId, "2099-01-05T23:00:00Z"); // Tuesday 0:00
        book(newPractitioner(), "2099-01-05T09:00:00Z");

        assertThat(appointmentService.findByPractitionerAndDay(practitionerId, MONDAY, IN_ORDER))
                .extracting(AppointmentResponse::slotStart)
                .containsExactly(Instant.parse("2099-01-04T23:00:00Z"), Instant.parse("2099-01-05T22:30:00Z"));
    }

    @Test
    void aDayNobodyCouldMeanIsEmptyAndNotAnError() {
        assertThat(appointmentService.findByPractitionerAndDay(practitionerId, LocalDate.MIN, IN_ORDER))
                .isEmpty();
        assertThat(appointmentService.findByPractitionerAndDay(practitionerId, LocalDate.MAX, IN_ORDER))
                .isEmpty();
    }

    /** The error handling in healthpack-common makes a 400 of this exception. Of others it makes a 500. */
    @Test
    void anUnknownSortFieldIsTheCallersMistakeInBothLists() {
        Pageable nonsense = PageRequest.of(0, 20, Sort.by("nonsense"));

        assertThatThrownBy(() -> appointmentService.findByPatientId(patientId, nonsense))
                .isInstanceOf(PropertyReferenceException.class);
        assertThatThrownBy(() -> appointmentService.findByPractitionerAndDay(practitionerId, MONDAY, nonsense))
                .isInstanceOf(PropertyReferenceException.class);
    }

    @Test
    void aPatientsAppointmentsComeOnePageAtATime() {
        book(practitionerId, "2099-01-05T09:00:00Z");
        book(practitionerId, "2099-01-05T10:00:00Z");
        book(practitionerId, "2099-01-05T11:00:00Z");

        Page<AppointmentResponse> newestFirst = appointmentService.findByPatientId(
                patientId, PageRequest.of(0, 2, Sort.by("slotStart").descending()));

        assertThat(newestFirst.getTotalElements()).isEqualTo(3);
        assertThat(newestFirst)
                .extracting(AppointmentResponse::slotStart)
                .containsExactly(Instant.parse("2099-01-05T11:00:00Z"), Instant.parse("2099-01-05T10:00:00Z"));
        assertThat(appointmentService.findByPatientId(UUID.randomUUID(), IN_ORDER))
                .isEmpty();
    }

    private void book(UUID practitioner, String start) {
        Instant from = Instant.parse(start);
        appointments.saveAndFlush(Appointment.builder()
                .practitionerId(practitioner)
                .patientId(patientId)
                .slotStart(from)
                .slotEnd(from.plusSeconds(1800))
                .build());
    }

    private UUID newPractitioner() {
        return practitioners
                .saveAndFlush(Practitioner.builder()
                        .npi(UUID.randomUUID().toString().substring(0, 20))
                        .fullName("Dr. Invented")
                        .specialty(Specialty.CARDIOLOGY)
                        .build())
                .getId();
    }
}
