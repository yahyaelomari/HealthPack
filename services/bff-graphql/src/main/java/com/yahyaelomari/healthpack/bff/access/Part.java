package com.yahyaelomari.healthpack.bff.access;

import com.yahyaelomari.healthpack.common.security.Roles;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import lombok.Getter;

/**
 * What there is to see of a patient besides the name, and which staff may see it. Patients see all of their own record.
 */
@Getter
public enum Part {
    RECORD_NUMBER("record number", Roles.PRACTITIONER, Roles.ADMIN),
    LIFE_DATES("dates of birth and death", Roles.PRACTITIONER, Roles.ADMIN),
    APPOINTMENTS("appointments", Roles.PRACTITIONER, Roles.ADMIN),
    /** Why the patient comes. That is clinical, so an administrator sees when somebody comes and not why. */
    REASON("reason of an appointment", Roles.PRACTITIONER),
    TIMELINE("timeline", Roles.PRACTITIONER),
    LAB_VALUES("lab values", Roles.PRACTITIONER),
    PRESCRIPTIONS("prescriptions", Roles.PRACTITIONER, Roles.PHARMACIST);

    private final String label;
    private final Set<String> staff;

    Part(String label, String... staff) {
        this.label = label;
        this.staff = Set.of(staff);
    }

    static Set<Part> all() {
        return EnumSet.allOf(Part.class);
    }

    static Set<Part> visibleTo(Collection<String> roles) {
        Set<Part> visible = all();
        visible.removeIf(part -> Collections.disjoint(part.staff, roles));
        return visible;
    }
}
