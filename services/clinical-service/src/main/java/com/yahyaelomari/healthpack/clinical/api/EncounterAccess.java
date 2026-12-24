package com.yahyaelomari.healthpack.clinical.api;

import com.yahyaelomari.healthpack.clinical.api.dto.EncounterResponse;
import com.yahyaelomari.healthpack.clinical.exception.EncounterNotFoundException;
import com.yahyaelomari.healthpack.clinical.service.EncounterService;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Everything recorded in a visit belongs to the visit's patient, so the encounter decides who may read it. */
@Component
@RequiredArgsConstructor
class EncounterAccess {

    private final EncounterService encounterService;
    private final PatientAccess patientAccess;

    /** Someone else's encounter looks exactly like one that doesn't exist. */
    EncounterResponse findIfAllowed(UUID encounterId) {
        EncounterResponse encounter = encounterService.findById(encounterId);
        if (!patientAccess.allows(encounter.patientId(), Roles.PRACTITIONER)) {
            throw new EncounterNotFoundException(encounterId);
        }
        return encounter;
    }
}
