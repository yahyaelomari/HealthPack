package com.yahyaelomari.healthpack.pharmacy.event;

import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what happened to a prescription. Call it in the transaction that saves the
 * change. {@code events/prescriptions.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class PrescriptionFacts {

    static final String TOPIC = "healthpack.prescriptions";

    private final EventOutbox outbox;

    public void issued(Prescription prescription) {
        publish("prescription.issued", prescription);
    }

    /** Once for each time, refills included. */
    public void dispensed(Prescription prescription) {
        publish("prescription.dispensed", prescription);
    }

    public void cancelled(Prescription prescription) {
        publish("prescription.cancelled", prescription);
    }

    private void publish(String type, Prescription prescription) {
        outbox.add(
                TOPIC,
                type,
                prescription.getId(),
                new Data(prescription.getPatientId(), prescription.getPractitionerId(), prescription.getEncounterId()));
    }

    /** Neither the drug nor how much of it: a drug tells what someone suffers from. */
    private record Data(UUID patientId, UUID practitionerId, UUID encounterId) {}
}
