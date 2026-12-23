package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.common.outbox.Outbox;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.event.RenderPdf;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import java.time.Clock;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Has document-service make the paper a patient can bring along. Like {@link PatientNotices} it goes through
 * the outbox, so call it in the transaction that saves the appointment, after the save.
 */
@Component
@RequiredArgsConstructor
public class ConfirmationPdf {

    static final String QUEUE = "pdf.render";

    private final Outbox outbox;
    private final PractitionerRepository practitioners;
    private final Clock clinicClock;

    public void request(Appointment appointment) {
        Practitioner practitioner =
                practitioners.findById(appointment.getPractitionerId()).orElseThrow();
        // The version: a confirmed appointment that is moved needs a new paper
        String key = "appointment-confirmation:" + appointment.getId() + ":" + appointment.getVersion();
        Map<String, String> content = Map.of(
                "practitioner", practitioner.getFullName(),
                "startsAt", appointment.getSlotStart().toString(),
                "endsAt", appointment.getSlotEnd().toString(),
                "timeZone", clinicClock.getZone().getId());
        outbox.add(
                QUEUE,
                "appointment-confirmation",
                new RenderPdf(key, "APPOINTMENT_CONFIRMATION", appointment.getPatientId(), content));
    }
}
