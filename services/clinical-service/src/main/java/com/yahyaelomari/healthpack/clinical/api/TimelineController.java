package com.yahyaelomari.healthpack.clinical.api;

import com.yahyaelomari.healthpack.clinical.api.dto.TimelineEntryResponse;
import com.yahyaelomari.healthpack.clinical.domain.TimelineKind;
import com.yahyaelomari.healthpack.clinical.service.TimelineService;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/timeline")
@RequiredArgsConstructor
public class TimelineController {

    private final TimelineService timelineService;
    private final PatientAccess patientAccess;

    /** A patient's visits and what was found in them, in one list, newest first. */
    @GetMapping
    public Page<TimelineEntryResponse> findByPatient(
            @RequestParam UUID patientId,
            @RequestParam(name = "kind", defaultValue = "") Set<TimelineKind> kinds,
            @ParameterObject
                    @PageableDefault(
                            size = 20,
                            sort = {"happenedAt", "id"},
                            direction = Sort.Direction.DESC)
                    Pageable pageable) {
        patientAccess.check(patientId, Roles.PRACTITIONER);
        return timelineService.ofPatient(patientId, kinds, pageable);
    }
}
