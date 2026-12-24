package com.yahyaelomari.healthpack.patient.event;

import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import com.yahyaelomari.healthpack.patient.domain.Patient;
import com.yahyaelomari.healthpack.patient.domain.PatientStatus;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what happened to a patient. Call it in the transaction that saves the
 * patient. {@code events/patients.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class PatientFacts {

    static final String TOPIC = "healthpack.patients";

    private final EventOutbox outbox;

    public void registered(Patient patient) {
        publish("patient.registered", patient);
    }

    public void updated(Patient patient) {
        publish("patient.updated", patient);
    }

    public void deactivated(Patient patient) {
        publish("patient.deactivated", patient);
    }

    public void reactivated(Patient patient) {
        publish("patient.reactivated", patient);
    }

    public void died(Patient patient) {
        publish("patient.died", patient);
    }

    private void publish(String type, Patient patient) {
        outbox.add(TOPIC, type, patient.getId(), new Data(patient.getId(), patient.getStatus()));
    }

    /** No name and no date: whoever needs them asks patient-service, which checks who may know. */
    private record Data(UUID patientId, PatientStatus status) {}
}
