package com.yahyaelomari.healthpack.scheduling.event;

import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what happened to a practitioner's record. Call it in the transaction that
 * saves the change. {@code events/practitioners.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class PractitionerFacts {

    static final String TOPIC = "healthpack.practitioners";

    private final EventOutbox outbox;

    public void registered(Practitioner practitioner) {
        publish("practitioner.registered", practitioner);
    }

    /** Whoever changes the address decides who gets the alerts. The audit log remembers who that was. */
    public void contactChanged(Practitioner practitioner) {
        publish("practitioner.contact-changed", practitioner);
    }

    private void publish(String type, Practitioner practitioner) {
        outbox.add(TOPIC, type, practitioner.getId(), Map.of());
    }
}
