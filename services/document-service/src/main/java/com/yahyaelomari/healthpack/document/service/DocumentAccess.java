package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.NotYourRecordException;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Which documents of a patient the caller may open. Whoever works at the clinic sees the types that their work needs, and
 * patients see all of their own. PatientAccess in healthpack-common doesn't fit: it opens a record or doesn't, and knows
 * no types.
 */
@Component
@RequiredArgsConstructor
public class DocumentAccess {

    private static final String PATIENT = "ROLE_" + Roles.PATIENT;

    private static final Map<String, Set<DocumentType>> FOR_WORK = Map.of(
            "ROLE_" + Roles.PRACTITIONER,
            EnumSet.of(DocumentType.APPOINTMENT_CONFIRMATION, DocumentType.LAB_REPORT, DocumentType.PRESCRIPTION),
            // Nothing clinical
            "ROLE_" + Roles.ADMIN,
            EnumSet.of(DocumentType.APPOINTMENT_CONFIRMATION, DocumentType.INVOICE, DocumentType.RECEIPT),
            "ROLE_" + Roles.PHARMACIST,
            EnumSet.of(DocumentType.PRESCRIPTION));

    private final LinkedPatientLookup logins;

    /**
     * Ask before a transaction starts, because for a patient it calls identity-service.
     *
     * @return the types to show, never none
     * @throws NotYourRecordException when the caller may see nothing of this patient
     */
    public Set<DocumentType> typesOf(UUID patientId) {
        Set<DocumentType> types = visible(patientId);
        if (types.isEmpty()) {
            throw new NotYourRecordException();
        }
        return types;
    }

    /** Answer "not found" when this is false, so that nobody can find out which documents exist. */
    public boolean allows(StoredDocument document) {
        return visible(document.getPatientId()).contains(document.getType());
    }

    /** Someone can work here and be a patient too, with the same login. Then both count, each for its own documents. */
    private Set<DocumentType> visible(UUID patientId) {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller == null) {
            return Set.of();
        }
        Set<String> roles = caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        if (roles.contains(PATIENT)
                && logins.patientOf(caller.getName()).filter(patientId::equals).isPresent()) {
            return EnumSet.allOf(DocumentType.class);
        }
        return roles.stream()
                .flatMap(role -> FOR_WORK.getOrDefault(role, Set.of()).stream())
                .collect(Collectors.toSet());
    }
}
