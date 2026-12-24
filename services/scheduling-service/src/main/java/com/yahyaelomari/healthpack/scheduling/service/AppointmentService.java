package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.BookAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.RescheduleAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.config.ReminderProperties;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;
import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import com.yahyaelomari.healthpack.scheduling.event.AppointmentFacts;
import com.yahyaelomari.healthpack.scheduling.exception.AppointmentNotFoundException;
import com.yahyaelomari.healthpack.scheduling.exception.AppointmentVersionConflictException;
import com.yahyaelomari.healthpack.scheduling.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotHeldException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotNotOfferedException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotUnavailableException;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientClient;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHolds;
import com.yahyaelomari.healthpack.scheduling.mapper.AppointmentMapper;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class AppointmentService {

    private static final int CENTURY = 100;

    private final AppointmentRepository appointmentRepository;
    private final AppointmentMapper appointmentMapper;
    private final PatientClient patientClient;
    private final AvailabilityService availabilityService;
    private final SlotHolds slotHolds;
    private final Clock clinicClock;
    private final PatientNotices notices;
    private final ConfirmationPdf confirmationPdf;
    private final AppointmentFacts facts;
    private final ReminderProperties reminders;
    private final TransactionOperations transaction;

    // No transaction here: the gRPC patient check must not hold a database connection. Only the save has one.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AppointmentResponse book(BookAppointmentRequest request, String login) {
        requireActive(request.patientId());
        requireOffered(request.practitionerId(), request.slotStart(), request.slotEnd());
        Slot slot = new Slot(request.slotStart(), request.slotEnd());
        if (!slotHolds
                .heldByOthers(request.practitionerId(), List.of(slot), login)
                .isEmpty()) {
            throw new SlotHeldException();
        }

        Appointment appointment = Appointment.builder()
                .practitionerId(request.practitionerId())
                .patientId(request.patientId())
                .slotStart(request.slotStart())
                .slotEnd(request.slotEnd())
                .reason(request.reason())
                .build();

        Appointment saved = transaction.execute(status -> {
            Appointment stored = saveOrThrowIfSlotTaken(appointment);
            notices.booked(stored);
            facts.booked(stored);
            return stored;
        });
        AppointmentResponse booked = appointmentMapper.toResponse(saved);
        slotHolds.release(request.practitionerId(), slot, login);
        return booked;
    }

    @Transactional(readOnly = true)
    public AppointmentResponse findById(UUID id) {
        return appointmentMapper.toResponse(getOrThrow(id));
    }

    @Transactional(readOnly = true)
    public Page<AppointmentResponse> findByPatientId(UUID patientId, Pageable pageable) {
        return appointmentRepository.findByPatientId(patientId, pageable).map(appointmentMapper::toResponse);
    }

    /** Cancelled appointments are in the list too, so the gap they leave is explained. */
    @Transactional(readOnly = true)
    public Page<AppointmentResponse> findByPractitionerAndDay(UUID practitionerId, LocalDate date, Pageable pageable) {
        LocalDate today = LocalDate.now(clinicClock);
        if (date.isBefore(today.minusYears(CENTURY)) || date.isAfter(today.plusYears(CENTURY))) {
            return Page.empty(pageable); // further away than the database can store a time
        }
        ZoneId zone = clinicClock.getZone();
        return appointmentRepository
                .findByPractitionerIdAndSlotStartGreaterThanEqualAndSlotStartLessThan(
                        practitionerId,
                        date.atStartOfDay(zone).toInstant(),
                        date.plusDays(1).atStartOfDay(zone).toInstant(),
                        pageable)
                .map(appointmentMapper::toResponse);
    }

    public AppointmentResponse confirm(UUID id) {
        Appointment appointment = getOrThrow(id);
        appointment.confirm();
        Appointment confirmed = appointmentRepository.saveAndFlush(appointment);
        confirmationPdf.request(confirmed);
        facts.confirmed(confirmed);
        return appointmentMapper.toResponse(confirmed);
    }

    public AppointmentResponse cancel(UUID id, String reason) {
        Appointment appointment = getOrThrow(id);
        appointment.cancel(reason);
        Appointment cancelled = appointmentRepository.saveAndFlush(appointment);
        notices.cancelled(cancelled);
        facts.cancelled(cancelled);
        return appointmentMapper.toResponse(cancelled);
    }

    /** After a patient's death. No message goes out, and a second call finds nothing left to cancel. */
    public void cancelComingOf(UUID patientId) {
        List<Appointment> coming = appointmentRepository.findByPatientIdAndStatusInAndSlotStartAfter(
                patientId, List.of(AppointmentStatus.REQUESTED, AppointmentStatus.CONFIRMED), clinicClock.instant());
        coming.forEach(appointment -> {
            appointment.cancel("The patient has died");
            facts.cancelled(appointment);
        });
    }

    public AppointmentResponse complete(UUID id) {
        Appointment appointment = getOrThrow(id);
        appointment.complete();
        Appointment completed = appointmentRepository.saveAndFlush(appointment);
        facts.completed(completed);
        return appointmentMapper.toResponse(completed);
    }

    public AppointmentResponse reschedule(UUID id, RescheduleAppointmentRequest request, long expectedVersion) {
        Appointment appointment = getOrThrow(id);

        if (appointment.getVersion() != expectedVersion) {
            throw new AppointmentVersionConflictException();
        }

        requireOffered(appointment.getPractitionerId(), request.slotStart(), request.slotEnd());
        appointment.reschedule(request.slotStart(), request.slotEnd());
        Appointment moved = saveOrThrowIfSlotTaken(appointment);
        notices.moved(moved);
        facts.moved(moved);
        if (moved.getStatus() == AppointmentStatus.CONFIRMED) {
            confirmationPdf.request(moved);
        }
        return appointmentMapper.toResponse(moved);
    }

    private void requireActive(UUID patientId) {
        switch (patientClient.stateOf(patientId)) {
            case MISSING -> throw new PatientNotFoundException(patientId);
            case CLOSED -> throw new StatusConflictException("Patient " + patientId + " is no longer active");
            case ACTIVE -> {} // go on
        }
    }

    private Appointment getOrThrow(UUID id) {
        return appointmentRepository.findById(id)
                .orElseThrow(() -> new AppointmentNotFoundException(id));
    }

    private void requireOffered(UUID practitionerId, Instant start, Instant end) {
        if (!availabilityService.isOffered(practitionerId, new Slot(start, end))) {
            throw new SlotNotOfferedException();
        }
    }

    // Shared by book() and reschedule(): both write a slotStart/slotEnd that
    // no_double_booking (V1__scheduling.sql) checks, and both can lose that
    // race the same two ways — see SlotUnavailableException's javadoc.
    private Appointment saveOrThrowIfSlotTaken(Appointment appointment) {
        appointment.planReminder(reminders.leadTime(), clinicClock.instant());
        try {
            return appointmentRepository.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException | CannotAcquireLockException e) {
            throw new SlotUnavailableException();
        }
    }
}
