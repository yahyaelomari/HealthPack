package com.yahyaelomari.healthpack.scheduling.event;

import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what happened to an appointment. Call it in the transaction that saves
 * the appointment. {@code events/appointments.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class AppointmentFacts {

    static final String TOPIC = "healthpack.appointments";

    private final EventOutbox outbox;

    public void booked(Appointment appointment) {
        publish("appointment.booked", appointment);
    }

    public void confirmed(Appointment appointment) {
        publish("appointment.confirmed", appointment);
    }

    public void moved(Appointment appointment) {
        publish("appointment.moved", appointment);
    }

    public void cancelled(Appointment appointment) {
        publish("appointment.cancelled", appointment);
    }

    public void completed(Appointment appointment) {
        publish("appointment.completed", appointment);
    }

    private void publish(String type, Appointment appointment) {
        Data data = new Data(
                appointment.getPatientId(),
                appointment.getPractitionerId(),
                appointment.getSlotStart(),
                appointment.getSlotEnd());
        outbox.add(TOPIC, type, appointment.getId(), data);
    }

    /** Without the reason: that is between the patient and the practitioner. */
    private record Data(UUID patientId, UUID practitionerId, Instant startsAt, Instant endsAt) {}
}
