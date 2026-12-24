package com.yahyaelomari.healthpack.scheduling.api;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.BookAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.CancelAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.RescheduleAppointmentRequest;
import com.yahyaelomari.healthpack.scheduling.exception.AppointmentNotFoundException;
import com.yahyaelomari.healthpack.scheduling.service.AppointmentService;
import jakarta.servlet.http.HttpServletRequest;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/appointments")
@RequiredArgsConstructor
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final PatientAccess patientAccess;
    private final HttpServletRequest http; // Spring puts the current one behind this

    @PostMapping
    public ResponseEntity<AppointmentResponse> book(
            @Valid @RequestBody BookAppointmentRequest request, Principal caller) {
        patientAccess.check(request.patientId(), Roles.PRACTITIONER, Roles.ADMIN);
        AppointmentResponse response = forCaller(appointmentService.book(request, caller.getName()));
        return ResponseEntity.created(URI.create("/api/v1/appointments/" + response.id())).body(response);
    }

    @GetMapping("/{id}")
    public AppointmentResponse findById(@PathVariable UUID id) {
        return forCaller(findIfAllowed(id));
    }

    @GetMapping
    public Page<AppointmentResponse> findByPatient(
            @RequestParam UUID patientId,
            @ParameterObject @PageableDefault(size = 20, sort = {"slotStart", "id"}, direction = Sort.Direction.DESC)
                    Pageable pageable) {
        patientAccess.check(patientId, Roles.PRACTITIONER, Roles.ADMIN);
        Page<AppointmentResponse> page = appointmentService.findByPatientId(patientId, pageable);
        return mayReadReasons(patientId) ? page : page.map(AppointmentResponse::withoutReasons);
    }

    @PostMapping("/{id}/confirm")
    public AppointmentResponse confirm(@PathVariable UUID id) {
        return forCaller(appointmentService.confirm(id));
    }

    @PostMapping("/{id}/cancel")
    public AppointmentResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelAppointmentRequest request) {
        findIfAllowed(id);
        return forCaller(appointmentService.cancel(id, request.reason()));
    }

    @PostMapping("/{id}/complete")
    public AppointmentResponse complete(@PathVariable UUID id) {
        return forCaller(appointmentService.complete(id));
    }

    // If-Match carries the version the caller last read — same convention as
    // patient-service's PUT /patients/{id}.
    @PutMapping("/{id}/reschedule")
    public AppointmentResponse reschedule(@PathVariable UUID id,
                                           @RequestHeader("If-Match") long ifMatch,
                                           @Valid @RequestBody RescheduleAppointmentRequest request) {
        findIfAllowed(id);
        return forCaller(appointmentService.reschedule(id, request, ifMatch));
    }

    // Someone else's appointment looks exactly like one that doesn't exist. The patient on an
    // appointment never changes, so checking before the update can't be outrun by another request.
    private AppointmentResponse findIfAllowed(UUID id) {
        AppointmentResponse appointment = appointmentService.findById(id);
        if (!patientAccess.allows(appointment.patientId(), Roles.PRACTITIONER, Roles.ADMIN)) {
            throw new AppointmentNotFoundException(id);
        }
        return appointment;
    }

    private AppointmentResponse forCaller(AppointmentResponse appointment) {
        return mayReadReasons(appointment.patientId()) ? appointment : appointment.withoutReasons();
    }

    /** Everybody who gets this far may, except an administrator who is neither a practitioner nor this patient. */
    private boolean mayReadReasons(UUID patientId) {
        return !http.isUserInRole(Roles.ADMIN) || patientAccess.allows(patientId, Roles.PRACTITIONER);
    }
}
