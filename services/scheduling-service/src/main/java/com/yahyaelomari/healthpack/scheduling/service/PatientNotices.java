package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.common.outbox.Outbox;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.event.SendNotification;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import java.time.Clock;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Has the patient told what happened to their appointment. The message goes through the outbox, so call
 * this in the transaction that saves the appointment, after the save: the version is part of the message.
 */
@Component
@RequiredArgsConstructor
public class PatientNotices {

    static final String QUEUE = "notify.send";

    private final Outbox outbox;
    private final PractitionerRepository practitioners;
    private final Clock clinicClock;

    public void booked(Appointment appointment) {
        send("appointment-booked", "APPOINTMENT_BOOKED", appointment);
    }

    public void moved(Appointment appointment) {
        send("appointment-moved", "APPOINTMENT_MOVED", appointment);
    }

    public void cancelled(Appointment appointment) {
        send("appointment-cancelled", "APPOINTMENT_CANCELLED", appointment);
    }

    public void comingUp(Appointment appointment) {
        send("appointment-reminder", "APPOINTMENT_REMINDER", appointment);
    }

    private void send(String type, String template, Appointment appointment) {
        Practitioner practitioner =
                practitioners.findById(appointment.getPractitionerId()).orElseThrow();
        // The version tells two moves of one appointment apart, and is the same when a message is repeated
        String key = type + ":" + appointment.getId() + ":" + appointment.getVersion();
        Map<String, String> variables = Map.of(
                "practitioner", practitioner.getFullName(),
                "startsAt", appointment.getSlotStart().toString(),
                "timeZone", clinicClock.getZone().getId());
        outbox.add(
                QUEUE,
                type,
                new SendNotification(
                        key,
                        "PATIENT",
                        appointment.getPatientId(),
                        template,
                        "ROUTINE",
                        variables,
                        appointment.getSlotStart()));
    }
}
