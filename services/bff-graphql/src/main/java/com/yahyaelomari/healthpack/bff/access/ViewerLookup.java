package com.yahyaelomari.healthpack.bff.access;

import com.yahyaelomari.healthpack.bff.grpc.IdentityClient;
import com.yahyaelomari.healthpack.common.security.IdentityUnavailableException;
import com.yahyaelomari.healthpack.common.security.Roles;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Finds out what the caller may see. PatientAccess in healthpack-common doesn't fit: it asks once for each patient, and
 * for staff it says yes without saying to which part.
 */
@Component
@RequiredArgsConstructor
public class ViewerLookup {

    private final IdentityClient identity;

    /** @throws IdentityUnavailableException when nobody can tell whose record is the caller's own */
    public Viewer current() {
        Login login = Login.current();
        // A practitioner sees every record anyway, so their work goes on when identity-service is down
        boolean ownRecordMatters = login.has(Roles.PATIENT) && !login.has(Roles.PRACTITIONER);
        UUID own = ownRecordMatters ? identity.recordsOf(login.subject()).patientId() : null;
        return new Viewer(login.roles(), own);
    }
}
