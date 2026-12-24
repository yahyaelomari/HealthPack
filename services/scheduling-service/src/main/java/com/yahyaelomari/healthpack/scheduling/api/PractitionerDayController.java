package com.yahyaelomari.healthpack.scheduling.api;

import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.service.AppointmentService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Who a practitioner sees on a day, and for practitioners also why. For staff only: it names other people's patients. */
@RestController
@RequiredArgsConstructor
public class PractitionerDayController {

    private final AppointmentService appointmentService;
    private final HttpServletRequest http; // Spring puts the current one behind this

    /** The date is a day at the clinic, so midnight is midnight there and not in UTC. */
    @GetMapping("/api/v1/practitioners/{practitionerId}/appointments")
    public Page<AppointmentResponse> findByDay(
            @PathVariable UUID practitionerId,
            @RequestParam LocalDate date,
            @ParameterObject
                    @PageableDefault(
                            size = 50,
                            sort = {"slotStart", "id"})
                    Pageable pageable) {
        Page<AppointmentResponse> day = appointmentService.findByPractitionerAndDay(practitionerId, date, pageable);
        return http.isUserInRole(Roles.PRACTITIONER) ? day : day.map(AppointmentResponse::withoutReasons);
    }
}
