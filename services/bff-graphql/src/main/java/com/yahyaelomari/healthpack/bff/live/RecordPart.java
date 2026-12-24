package com.yahyaelomari.healthpack.bff.live;

import com.yahyaelomari.healthpack.bff.access.Part;
import java.util.EnumSet;
import java.util.Set;

/** The parts of a record that an open page keeps up to date, and the facts after which each of them looks different. */
public enum RecordPart {
    APPOINTMENTS(
            Part.APPOINTMENTS,
            "appointment.booked",
            "appointment.confirmed",
            "appointment.moved",
            "appointment.cancelled",
            "appointment.completed"),
    TIMELINE(
            Part.TIMELINE,
            "encounter.started",
            "encounter.finished",
            "encounter.cancelled",
            "observation.recorded",
            "condition.diagnosed",
            "condition.resolved",
            RecordPart.LAB_RESULT),
    LAB_VALUES(Part.LAB_VALUES, RecordPart.LAB_RESULT),
    PRESCRIPTIONS(Part.PRESCRIPTIONS, "prescription.issued", "prescription.dispensed", "prescription.cancelled");

    /** A finished laboratory report is the one fact that touches two parts. */
    public static final String LAB_RESULT = "lab-result.finalized";

    private final Part part;
    private final Set<String> facts;

    RecordPart(Part part, String... facts) {
        this.part = part;
        this.facts = Set.of(facts);
    }

    /** @return nothing for a type that changes no page, and that includes types which don't exist yet */
    public static Set<RecordPart> changedBy(String type) {
        Set<RecordPart> changed = EnumSet.allOf(RecordPart.class);
        changed.removeIf(recordPart -> !recordPart.facts.contains(type));
        return changed;
    }

    /** @param visible what the caller may see of the record */
    public static Set<RecordPart> among(Set<Part> visible) {
        Set<RecordPart> among = EnumSet.allOf(RecordPart.class);
        among.removeIf(recordPart -> !visible.contains(recordPart.part));
        return among;
    }
}
