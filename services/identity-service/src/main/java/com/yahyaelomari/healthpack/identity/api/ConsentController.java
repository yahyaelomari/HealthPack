package com.yahyaelomari.healthpack.identity.api;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.identity.api.dto.ConsentResponse;
import com.yahyaelomari.healthpack.identity.api.dto.ConsentStateResponse;
import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import com.yahyaelomari.healthpack.identity.exception.NoPatientRecordException;
import com.yahyaelomari.healthpack.identity.service.ConsentService;
import io.swagger.v3.oas.annotations.Operation;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/consents")
@RequiredArgsConstructor
public class ConsentController {

    private final ConsentService consents;
    private final LinkedPatientLookup logins;
    private final PatientAccess patientAccess;

    @GetMapping
    @Operation(summary = "What the patient allows now, and since when")
    public List<ConsentStateResponse> findByPatient(@RequestParam UUID patientId) {
        patientAccess.check(patientId, Roles.PRACTITIONER, Roles.ADMIN);
        return consents.statesOf(patientId);
    }

    @GetMapping("/history")
    @Operation(summary = "Everything the patient ever allowed, newest first, and when they took it back")
    public Page<ConsentResponse> history(
            @RequestParam UUID patientId,
            @ParameterObject
                    @PageableDefault(
                            size = 20,
                            sort = {"grantedAt", "id"},
                            direction = Sort.Direction.DESC)
                    Pageable pageable) {
        patientAccess.check(patientId, Roles.PRACTITIONER, Roles.ADMIN);
        return consents.historyOf(patientId, pageable);
    }

    @PutMapping("/{scope}")
    @Operation(summary = "Allow something, as the patient; allowing it twice changes nothing")
    public ConsentStateResponse grant(@PathVariable ConsentScope scope, Principal caller) {
        return consents.grant(ownPatient(caller), scope);
    }

    @DeleteMapping("/{scope}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Take it back, as the patient; it counts at once")
    public void withdraw(@PathVariable ConsentScope scope, Principal caller) {
        consents.withdraw(ownPatient(caller), scope);
    }

    /** Never an ID from the request, so nobody can decide for someone else. */
    private UUID ownPatient(Principal caller) {
        return logins.patientOf(caller.getName()).orElseThrow(NoPatientRecordException::new);
    }
}
