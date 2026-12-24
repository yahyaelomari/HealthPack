package com.yahyaelomari.healthpack.lab.api;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.lab.api.dto.LabResultResponse;
import com.yahyaelomari.healthpack.lab.service.LabOrderService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class LabResultController {

    private final LabOrderService labOrders;
    private final PatientAccess patientAccess;

    /** Everything that was ever measured for a patient, newest first. With a code it is the course of one value. */
    @GetMapping("/api/v1/lab-results")
    public Page<LabResultResponse> findByPatient(
            @RequestParam UUID patientId,
            @RequestParam(defaultValue = "") String code,
            @ParameterObject
                    @PageableDefault(
                            size = 20,
                            sort = {"measuredAt", "id"},
                            direction = Sort.Direction.DESC)
                    Pageable pageable) {
        patientAccess.check(patientId, Roles.PRACTITIONER);
        return labOrders.resultsOfPatient(patientId, code, pageable);
    }
}
