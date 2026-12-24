package com.yahyaelomari.healthpack.pharmacy.api;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.pharmacy.api.dto.CancelPrescriptionRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.DispenseRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.DispenseResponse;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuePrescriptionRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuedPrescriptionResponse;
import com.yahyaelomari.healthpack.pharmacy.api.dto.PrescriptionResponse;
import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import com.yahyaelomari.healthpack.pharmacy.exception.PrescriptionNotFoundException;
import com.yahyaelomari.healthpack.pharmacy.service.DispenseService;
import com.yahyaelomari.healthpack.pharmacy.service.PrescriptionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/prescriptions")
@RequiredArgsConstructor
public class PrescriptionController {

    private final PrescriptionService prescriptions;
    private final DispenseService dispenses;
    private final PatientAccess patientAccess;

    @PostMapping
    public ResponseEntity<IssuedPrescriptionResponse> issue(@Valid @RequestBody IssuePrescriptionRequest request) {
        IssuedPrescriptionResponse prescription = prescriptions.issue(request);
        return ResponseEntity.created(URI.create("/api/v1/prescriptions/" + prescription.id()))
                .body(prescription);
    }

    @GetMapping("/{id}")
    public PrescriptionResponse findById(@PathVariable UUID id, HttpServletRequest caller) {
        return forCaller(findIfAllowed(id), caller);
    }

    @GetMapping
    public Page<PrescriptionResponse> findByPatient(
            @RequestParam UUID patientId,
            @RequestParam(name = "status", defaultValue = "") Set<PrescriptionStatus> statuses,
            @ParameterObject
                    @PageableDefault(
                            size = 20,
                            sort = {"issuedAt", "id"},
                            direction = Sort.Direction.DESC)
                    Pageable pageable,
            HttpServletRequest caller) {
        patientAccess.check(patientId, Roles.PRACTITIONER, Roles.PHARMACIST);
        return prescriptions
                .ofPatient(patientId, statuses, pageable)
                .map(prescription -> forCaller(prescription, caller));
    }

    @PostMapping("/{id}/cancel")
    public PrescriptionResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelPrescriptionRequest request) {
        return prescriptions.cancel(id, request.reason());
    }

    /**
     * The first time hands out the prescription, and every later one uses a refill.
     *
     * @param idempotencyKey a new one for each time. A repeat with the same one gets the first answer again
     */
    @PostMapping("/{id}/dispense")
    public DispenseResponse dispense(
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DispenseRequest request) {
        return dispenses.dispense(id, idempotencyKey, request);
    }

    /** Each time it was handed out. An empty list means that nobody fetched it yet. */
    @GetMapping("/{id}/dispenses")
    public List<DispenseResponse> dispensesOf(@PathVariable UUID id) {
        findIfAllowed(id);
        return dispenses.of(id);
    }

    /** Someone else's prescription looks exactly like one that doesn't exist. */
    private PrescriptionResponse findIfAllowed(UUID id) {
        PrescriptionResponse prescription = prescriptions.findById(id);
        if (!patientAccess.allows(prescription.patientId(), Roles.PRACTITIONER, Roles.PHARMACIST)) {
            throw new PrescriptionNotFoundException(id);
        }
        return prescription;
    }

    /** An override reason is a note from one professional to another. Whoever isn't known to be one doesn't get it. */
    private static PrescriptionResponse forCaller(PrescriptionResponse prescription, HttpServletRequest caller) {
        return caller.isUserInRole(Roles.PRACTITIONER) || caller.isUserInRole(Roles.PHARMACIST)
                ? prescription
                : prescription.withOverrideReason(null);
    }
}
