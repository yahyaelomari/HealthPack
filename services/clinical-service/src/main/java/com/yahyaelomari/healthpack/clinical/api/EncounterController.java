package com.yahyaelomari.healthpack.clinical.api;

import com.yahyaelomari.healthpack.clinical.api.dto.CancelEncounterRequest;
import com.yahyaelomari.healthpack.clinical.api.dto.EncounterResponse;
import com.yahyaelomari.healthpack.clinical.api.dto.FinishEncounterRequest;
import com.yahyaelomari.healthpack.clinical.api.dto.OpenEncounterRequest;
import com.yahyaelomari.healthpack.clinical.service.EncounterService;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/encounters")
@RequiredArgsConstructor
public class EncounterController {

    private final EncounterService encounterService;
    private final EncounterAccess encounterAccess;
    private final PatientAccess patientAccess;

    @PostMapping
    public ResponseEntity<EncounterResponse> open(@Valid @RequestBody OpenEncounterRequest request) {
        EncounterResponse response = encounterService.open(request);
        return ResponseEntity.created(URI.create("/api/v1/encounters/" + response.id())).body(response);
    }

    @GetMapping("/{id}")
    public EncounterResponse findById(@PathVariable UUID id) {
        return encounterAccess.findIfAllowed(id);
    }

    @GetMapping
    public Page<EncounterResponse> findByPatient(
            @RequestParam UUID patientId,
            @ParameterObject @PageableDefault(size = 20, sort = {"startedAt", "id"}, direction = Sort.Direction.DESC)
                    Pageable pageable) {
        patientAccess.check(patientId, Roles.PRACTITIONER);
        return encounterService.findByPatientId(patientId, pageable);
    }

    @PostMapping("/{id}/finish")
    public EncounterResponse finish(@PathVariable UUID id, @Valid @RequestBody FinishEncounterRequest request) {
        return encounterService.finish(id, request.endedAt());
    }

    @PostMapping("/{id}/cancel")
    public EncounterResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelEncounterRequest request) {
        return encounterService.cancel(id, request.reason());
    }
}