package com.yahyaelomari.healthpack.common.security;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Decides whose records the caller may open. The filter chain checks the role; this checks the
 * owner, which only the service can know. A patient passes for the patient their login is linked to,
 * and staff pass if the caller names their role. Everyone else, no login at all included, is refused.
 *
 * <p>Name the same staff as the rule for the endpoint in SecurityConfig, without PATIENT. It has to be
 * said twice because someone who works here can be a patient too, with the same login: the rule lets
 * them in as a patient, and then their other role must not open everyone's records.
 *
 * <p>Call it in the controller, before anything is read when the patient ID is in the request.
 */
public class PatientAccess {

    private static final String PREFIX = "ROLE_";

    private final LinkedPatientLookup lookup;

    public PatientAccess(LinkedPatientLookup lookup) {
        this.lookup = lookup;
    }

    /**
     * @param staff the roles that may open every patient's records here, from {@link Roles}; none
     *     means that patients open their own and nobody else gets in
     * @throws NotYourRecordException when the caller may not open this patient's records
     */
    public void check(UUID patientId, String... staff) {
        if (!allows(patientId, staff)) {
            throw new NotYourRecordException();
        }
    }

    /**
     * For a record found by its own ID: answer "not found" when this is false, so that nobody can
     * find out which IDs exist.
     *
     * @param staff as for {@link #check}
     */
    public boolean allows(UUID patientId, String... staff) {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller == null || !caller.isAuthenticated() || patientId == null) {
            return false;
        }
        Set<String> roles = caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        if (Stream.of(staff).anyMatch(role -> roles.contains(PREFIX + role))) {
            return true;
        }
        return roles.contains(PREFIX + Roles.PATIENT)
                && lookup.patientOf(caller.getName()).filter(patientId::equals).isPresent();
    }
}
