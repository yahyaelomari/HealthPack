package com.yahyaelomari.healthpack.bff.live;

import static com.yahyaelomari.healthpack.bff.live.RecordPart.APPOINTMENTS;
import static com.yahyaelomari.healthpack.bff.live.RecordPart.LAB_VALUES;
import static com.yahyaelomari.healthpack.bff.live.RecordPart.PRESCRIPTIONS;
import static com.yahyaelomari.healthpack.bff.live.RecordPart.TIMELINE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import com.yahyaelomari.healthpack.bff.access.Part;
import com.yahyaelomari.healthpack.bff.support.Broker;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Against the examples that the publishers' tests are held to, so a type that gets another name is found here. */
class RecordPartTest {

    @Test
    void everyFactThatIsPublishedChangesTheRightParts() {
        Map<String, Set<RecordPart>> changed = new TreeMap<>();
        Broker.TOPICS.stream()
                .flatMap(topic -> Broker.examples(topic).stream())
                .map(fact -> fact.path("type").asString())
                .forEach(type -> changed.put(type, RecordPart.changedBy(type)));

        assertThat(changed)
                .containsOnly(
                        entry("appointment.booked", Set.of(APPOINTMENTS)),
                        entry("appointment.confirmed", Set.of(APPOINTMENTS)),
                        entry("appointment.moved", Set.of(APPOINTMENTS)),
                        entry("appointment.cancelled", Set.of(APPOINTMENTS)),
                        entry("appointment.completed", Set.of(APPOINTMENTS)),
                        entry("encounter.started", Set.of(TIMELINE)),
                        entry("encounter.finished", Set.of(TIMELINE)),
                        entry("encounter.cancelled", Set.of(TIMELINE)),
                        entry("observation.recorded", Set.of(TIMELINE)),
                        entry("condition.diagnosed", Set.of(TIMELINE)),
                        entry("condition.resolved", Set.of(TIMELINE)),
                        entry("lab-order.placed", Set.of()),
                        entry("lab-order.cancelled", Set.of()),
                        entry("lab-result.finalized", Set.of(LAB_VALUES, TIMELINE)),
                        entry("prescription.issued", Set.of(PRESCRIPTIONS)),
                        entry("prescription.dispensed", Set.of(PRESCRIPTIONS)),
                        entry("prescription.cancelled", Set.of(PRESCRIPTIONS)));
    }

    @Test
    void aTypeThatNobodyKnowsChangesNothing() {
        assertThat(RecordPart.changedBy("appointment.forgotten")).isEmpty();
        assertThat(RecordPart.changedBy("")).isEmpty();
    }

    @Test
    void nobodyHearsOfAPartThatTheyMayNotSee() {
        assertThat(RecordPart.among(Set.of(Part.PRESCRIPTIONS, Part.RECORD_NUMBER)))
                .containsExactly(PRESCRIPTIONS);
        assertThat(RecordPart.among(Set.of(Part.values()))).containsExactly(RecordPart.values());
    }
}
