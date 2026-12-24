package com.yahyaelomari.healthpack.billing.api;

import com.yahyaelomari.healthpack.billing.api.dto.InvoiceResponse;
import com.yahyaelomari.healthpack.billing.exception.InvoiceNotFoundException;
import com.yahyaelomari.healthpack.billing.service.InvoiceService;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.Roles;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

/**
 * An administrator opens every invoice, and a patient their own ones. PatientAccess in healthpack-common doesn't fit:
 * it lets everyone in who works at the clinic. A practitioner who is a patient here too, with the same login, could then
 * see what others have to pay.
 */
@Component
@RequiredArgsConstructor
class InvoiceAccess {

    private static final String ADMIN = "ROLE_" + Roles.ADMIN;

    private final InvoiceService invoices;
    private final LinkedPatientLookup logins;

    /** Someone else's invoice, and one that isn't issued yet, look exactly like one that doesn't exist. */
    InvoiceResponse findIfAllowed(UUID id, Authentication caller) {
        InvoiceResponse invoice = invoices.findById(id);
        if (isAdmin(caller) || (invoice.number() != null && isPatient(caller, invoice.patientId()))) {
            return invoice;
        }
        throw new InvoiceNotFoundException(id);
    }

    /** For what only the patient does, such as paying. An administrator who is a patient here too pays their own ones. */
    void requireOwn(UUID id, Authentication caller) {
        InvoiceResponse invoice = invoices.findById(id);
        if (invoice.number() == null || !isPatient(caller, invoice.patientId())) {
            throw new InvoiceNotFoundException(id);
        }
    }

    boolean isAdmin(Authentication caller) {
        return caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(ADMIN::equals);
    }

    boolean isPatient(Authentication caller, UUID patientId) {
        return logins.patientOf(caller.getName())
                .filter(own -> own.equals(patientId))
                .isPresent();
    }
}
