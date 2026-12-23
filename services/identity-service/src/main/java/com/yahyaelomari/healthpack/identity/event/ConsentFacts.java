package com.yahyaelomari.healthpack.identity.event;

import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import com.yahyaelomari.healthpack.identity.domain.Consent;
import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what a patient allowed or took back. Call it in the transaction that saves
 * the change. {@code events/consents.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class ConsentFacts {

    static final String TOPIC = "healthpack.consents";

    private final EventOutbox outbox;

    public void granted(Consent consent) {
        publish("consent.granted", consent);
    }

    public void withdrawn(Consent consent) {
        publish("consent.withdrawn", consent);
    }

    /**
     * About the patient and not about the consent, because the subject is the key in Kafka and only facts with the same
     * key stay in order. Allowing it again is a new consent: with a key of its own, that yes could be read before the
     * withdrawal it came after, and the reader would end up with a no.
     */
    private void publish(String type, Consent consent) {
        UUID patientId = consent.getPatientId();
        outbox.add(TOPIC, type, patientId, new Data(patientId, consent.getId(), consent.getScope()));
    }

    private record Data(UUID patientId, UUID consentId, ConsentScope scope) {}
}
