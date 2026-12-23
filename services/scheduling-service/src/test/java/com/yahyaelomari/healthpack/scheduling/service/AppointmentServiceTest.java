package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.scheduling.api.dto.BookAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.RescheduleAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.config.ReminderProperties;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import com.yahyaelomari.healthpack.scheduling.event.AppointmentFacts;
import com.yahyaelomari.healthpack.scheduling.exception.AppointmentNotFoundException;
import com.yahyaelomari.healthpack.scheduling.exception.AppointmentVersionConflictException;
import com.yahyaelomari.healthpack.scheduling.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotHeldException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotNotOfferedException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotUnavailableException;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientClient;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientState;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHolds;
import com.yahyaelomari.healthpack.scheduling.mapper.AppointmentMapper;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The two "loses the race" tests are the point of this class: proving
 * {@link AppointmentService} translates both of no_double_booking's failure
 * modes — found the hard way in Feat #13 — into the one exception a caller
 * actually wants to see.
 */
@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private AppointmentMapper appointmentMapper;

    @Mock
    private PatientClient patientClient;

    @Mock
    private AvailabilityService availabilityService;

    @Mock
    private SlotHolds slotHolds;

    @Mock
    private PatientNotices notices;

    @Mock
    private ConfirmationPdf confirmationPdf;

    @Mock
    private AppointmentFacts facts;

    @Spy
    private TransactionOperations transaction = TransactionOperations.withoutTransaction();

    @Spy
    private ReminderProperties reminders = new ReminderProperties(Duration.ofHours(24), Duration.ofMinutes(5));

    @Spy
    private Clock clinicClock = Clock.systemUTC();

    @InjectMocks
    private AppointmentService appointmentService;

    @Test
    void bookThrowsSlotUnavailableOnAConstraintViolation() {
        when(patientClient.stateOf(any())).thenReturn(PatientState.ACTIVE);
        when(availabilityService.isOffered(any(), any())).thenReturn(true);
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenThrow(new DataIntegrityViolationException("no_double_booking"));

        assertThatThrownBy(() -> appointmentService.book(newBookRequest(), "me"))
                .isInstanceOf(SlotUnavailableException.class);
    }

    @Test
    void bookThrowsSlotUnavailableOnADeadlock() {
        when(patientClient.stateOf(any())).thenReturn(PatientState.ACTIVE);
        when(availabilityService.isOffered(any(), any())).thenReturn(true);
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenThrow(new CannotAcquireLockException("deadlock detected"));

        assertThatThrownBy(() -> appointmentService.book(newBookRequest(), "me"))
                .isInstanceOf(SlotUnavailableException.class);
    }

    @Test
    void bookThrowsPatientNotFoundWhenThePatientClientSaysItDoesNotExist() {
        when(patientClient.stateOf(any())).thenReturn(PatientState.MISSING);

        assertThatThrownBy(() -> appointmentService.book(newBookRequest(), "me"))
                .isInstanceOf(PatientNotFoundException.class);
    }

    @Test
    void nothingIsBookedForAPatientWhoLeft() {
        when(patientClient.stateOf(any())).thenReturn(PatientState.CLOSED);

        assertThatThrownBy(() -> appointmentService.book(newBookRequest(), "me")).isInstanceOf(StatusConflictException.class);
        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void aTimeThatIsNotOneOfTheSlotsIsNeverSaved() {
        when(patientClient.stateOf(any())).thenReturn(PatientState.ACTIVE);
        when(availabilityService.isOffered(any(), any())).thenReturn(false);

        assertThatThrownBy(() -> appointmentService.book(newBookRequest(), "me")).isInstanceOf(SlotNotOfferedException.class);
        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void aSlotSomeoneElseHoldsIsNotBookedAndMyOwnHoldEndsWithTheBooking() {
        BookAppointmentRequest request = newBookRequest();
        Slot slot = new Slot(request.slotStart(), request.slotEnd());
        when(patientClient.stateOf(any())).thenReturn(PatientState.ACTIVE);
        when(availabilityService.isOffered(any(), any())).thenReturn(true);
        when(slotHolds.heldByOthers(request.practitionerId(), List.of(slot), "me")).thenReturn(Set.of());
        when(slotHolds.heldByOthers(request.practitionerId(), List.of(slot), "late")).thenReturn(Set.of(slot));

        assertThatThrownBy(() -> appointmentService.book(request, "late")).isInstanceOf(SlotHeldException.class);
        verifyNoInteractions(appointmentRepository);

        appointmentService.book(request, "me");
        verify(slotHolds).release(request.practitionerId(), slot, "me");
    }

    @Test
    void anAppointmentCannotBeMovedOutsideTheWorkingHours() {
        UUID id = UUID.randomUUID();
        Instant start = Instant.now().plusSeconds(3600);
        Appointment existing = Appointment.builder()
                .practitionerId(UUID.randomUUID())
                .patientId(UUID.randomUUID())
                .slotStart(start)
                .slotEnd(start.plusSeconds(1800))
                .build();
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(existing));
        when(availabilityService.isOffered(any(), any())).thenReturn(false);
        RescheduleAppointmentRequest request =
                new RescheduleAppointmentRequest(start.plusSeconds(7200), start.plusSeconds(9000));

        assertThatThrownBy(() -> appointmentService.reschedule(id, request, existing.getVersion()))
                .isInstanceOf(SlotNotOfferedException.class);
        assertThat(existing.getSlotStart()).isEqualTo(start);
    }

    @Test
    void findByIdThrowsWhenTheAppointmentDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(appointmentRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> appointmentService.findById(id))
                .isInstanceOf(AppointmentNotFoundException.class);
    }

    @Test
    void rescheduleThrowsWhenTheCallerHasAStaleVersion() {
        UUID id = UUID.randomUUID();
        Appointment existing = Appointment.builder()
                .practitionerId(UUID.randomUUID())
                .patientId(UUID.randomUUID())
                .slotStart(Instant.now().plusSeconds(3600))
                .slotEnd(Instant.now().plusSeconds(5400))
                .build();
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(existing));

        long staleVersion = existing.getVersion() + 1;
        RescheduleAppointmentRequest request = new RescheduleAppointmentRequest(
                Instant.now().plusSeconds(7200), Instant.now().plusSeconds(9000));

        assertThatThrownBy(() -> appointmentService.reschedule(id, request, staleVersion))
                .isInstanceOf(AppointmentVersionConflictException.class);
    }

    private BookAppointmentRequest newBookRequest() {
        return new BookAppointmentRequest(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Instant.now().plusSeconds(3600),
                Instant.now().plusSeconds(5400),
                "check-up");
    }
}
