package com.yahyaelomari.healthpack.lab.event;

import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Every value that puts a patient in danger, on its way to {@link AlertTopology}, which turns it into an alert unless it
 * is a repeat. Call it in the transaction that saves the value.
 */
@Component
@RequiredArgsConstructor
public class CriticalValues {

    static final String TOPIC = "lab-service.critical-values";

    private final EventOutbox outbox;

    public void found(LabOrder order, LabResult result) {
        outbox.add(
                TOPIC,
                "lab-value.critical",
                series(order, result),
                new Data(order.getId(), order.getPatientId(), order.getPractitionerId(), order.getEncounterId()));
    }

    /**
     * The same for every value that would be a repeat of this one: the same test of the same patient, again too high or
     * again too low, and ordered by the same practitioner. Another one hasn't heard of it yet. As the key in Kafka it
     * also brings them all to the same copy of the service.
     */
    private static UUID series(LabOrder order, LabResult result) {
        String repeated = order.getPractitionerId() + " " + result.getPatientId() + " " + result.getCode() + " "
                + result.getFlag();
        return UUID.nameUUIDFromBytes(repeated.getBytes(StandardCharsets.UTF_8));
    }

    /** Neither the test nor the value: whoever gets the alert looks them up, with a login. */
    private record Data(UUID labOrderId, UUID patientId, UUID practitionerId, UUID encounterId) {}
}
