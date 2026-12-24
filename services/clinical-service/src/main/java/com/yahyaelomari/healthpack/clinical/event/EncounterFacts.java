package com.yahyaelomari.healthpack.clinical.event;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yahyaelomari.healthpack.clinical.domain.Condition;
import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.domain.Observation;
import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what happened during a visit. Call it in the transaction that saves the
 * change. {@code events/encounters.json} in healthpack-proto shows what a reader gets.
 *
 * <p>What was measured or diagnosed is a fact about the visit too, so that nobody reads it after "finished".
 */
@Component
@RequiredArgsConstructor
public class EncounterFacts {

    static final String TOPIC = "healthpack.encounters";

    private final EventOutbox outbox;

    public void started(Encounter encounter) {
        publish("encounter.started", encounter, null, null);
    }

    public void finished(Encounter encounter) {
        publish("encounter.finished", encounter, null, null);
    }

    public void cancelled(Encounter encounter) {
        publish("encounter.cancelled", encounter, null, null);
    }

    public void recorded(Observation observation, Encounter encounter) {
        publish("observation.recorded", encounter, observation.getId(), null);
    }

    public void diagnosed(Condition condition, Encounter encounter) {
        publish("condition.diagnosed", encounter, null, condition.getId());
    }

    public void resolved(Condition condition, Encounter encounter) {
        publish("condition.resolved", encounter, null, condition.getId());
    }

    private void publish(String type, Encounter encounter, UUID observationId, UUID conditionId) {
        Data data = new Data(
                encounter.getPatientId(),
                encounter.getPractitionerId(),
                encounter.getAppointmentId(),
                observationId,
                conditionId);
        outbox.add(TOPIC, type, encounter.getId(), data);
    }

    /** Not even the codes: which test someone had can say as much as its result. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Data(
            UUID patientId, UUID practitionerId, UUID appointmentId, UUID observationId, UUID conditionId) {}
}
