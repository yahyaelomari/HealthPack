package com.yahyaelomari.healthpack.lab.event;

import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what happened to a lab order. Call it in the transaction that saves the
 * change. {@code events/lab-orders.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class LabOrderFacts {

    static final String TOPIC = "healthpack.lab-orders";

    private final EventOutbox outbox;

    public void placed(LabOrder order) {
        publish("lab-order.placed", order);
    }

    public void cancelled(LabOrder order) {
        publish("lab-order.cancelled", order);
    }

    /** The results are in the record, and will not change. */
    public void finalized(LabOrder order) {
        publish("lab-result.finalized", order);
    }

    private void publish(String type, LabOrder order) {
        outbox.add(
                TOPIC,
                type,
                order.getId(),
                new Data(order.getPatientId(), order.getPractitionerId(), order.getEncounterId()));
    }

    /** Not which test it is: that can say as much about someone as its result. */
    private record Data(UUID patientId, UUID practitionerId, UUID encounterId) {}
}
