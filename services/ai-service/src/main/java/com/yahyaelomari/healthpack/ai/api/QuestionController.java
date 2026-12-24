package com.yahyaelomari.healthpack.ai.api;

import com.yahyaelomari.healthpack.ai.api.dto.QuestionResponse;
import com.yahyaelomari.healthpack.ai.service.QuestionHistory;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.NotYourRecordException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class QuestionController {

    private final QuestionHistory questions;
    private final LinkedPatientLookup linkedPatients;

    /** What the patient asked the assistant in the last 30 days, newest first. Nobody else sees it. */
    @GetMapping("/api/v1/ai/questions")
    public Page<QuestionResponse> findByPatient(
            @RequestParam UUID patientId,
            @ParameterObject
                    @PageableDefault(
                            size = 20,
                            sort = {"askedAt", "id"},
                            direction = Sort.Direction.DESC)
                    Pageable pageable,
            @AuthenticationPrincipal Jwt login) {
        // Not PatientAccess: it lets a practitioner read every patient, and a practitioner can be a patient too
        if (linkedPatients
                .patientOf(login.getSubject())
                .filter(patientId::equals)
                .isEmpty()) {
            throw new NotYourRecordException();
        }
        return questions.of(patientId, pageable);
    }
}
