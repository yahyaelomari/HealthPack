package com.yahyaelomari.healthpack.common.security;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Decides whose records the caller may open. The filter chain checks the role; this checks the
 * owner, which only the service can know. Staff pass. A patient passes for the patient their login
 * is linked to. Everyone else, no login at all included, is refused.
 *
 * <p>Call it in the controller, before anything is read when the patient ID is in the request.
 */
public class PatientAccess {

    private static final Set<String> STAFF =
            Set.of("ROLE_" + Roles.PRACTITIONER, "ROLE_" + Roles.PHARMACIST, "ROLE_" + Roles.ADMIN);
    private static final String PATIENT = "ROLE_" + Roles.PATIENT;

    private final LinkedPatientLookup lookup;

    public PatientAccess(LinkedPatientLookup lookup) {
        this.lookup = lookup;
    }

    /** @throws NotYourRecordException when the caller may not open this patient's records */
    public void check(UUID patientId) {
        if (!allows(patientId)) {
            throw new NotYourRecordException();
        }
    }

    /**
     * For a record found by its own ID: answer "not found" when this is false, so that nobody can
     * find out which IDs exist.
     */
    public boolean allows(UUID patientId) {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller == null || !caller.isAuthenticated() || patientId == null) {
            return false;
        }
        Set<String> roles = caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        if (roles.stream().anyMatch(STAFF::contains)) {
            return true;
        }
        return roles.contains(PATIENT)
                && lookup.patientOf(caller.getName()).filter(patientId::equals).isPresent();
    }
}
