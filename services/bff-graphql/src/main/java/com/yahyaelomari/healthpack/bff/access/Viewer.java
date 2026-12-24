package com.yahyaelomari.healthpack.bff.access;

import com.yahyaelomari.healthpack.common.security.Roles;
import jakarta.annotation.Nullable;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;

/**
 * Decides whose record a login may open, and which parts of it.
 *
 * @param ownPatientId the record that is the caller's own, or null
 */
public record Viewer(Set<String> roles, @Nullable UUID ownPatientId) {

    private static final Set<String> STAFF = Set.of(Roles.PRACTITIONER, Roles.ADMIN, Roles.PHARMACIST);

    /** When this is false, answer as if there were no such patient. */
    public boolean mayOpen(UUID patientId) {
        return patientId.equals(ownPatientId) || !Collections.disjoint(STAFF, roles);
    }

    /** An administrator who is a patient here too sees all of their own record, and no more than before of the others. */
    public Set<Part> partsOf(UUID patientId) {
        return patientId.equals(ownPatientId) ? Part.all() : Part.visibleTo(roles);
    }
}
