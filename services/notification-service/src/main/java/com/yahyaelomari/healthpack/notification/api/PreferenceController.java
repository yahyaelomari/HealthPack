package com.yahyaelomari.healthpack.notification.api;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.notification.api.dto.PreferenceResponse;
import com.yahyaelomari.healthpack.notification.api.dto.SetPreferenceRequest;
import com.yahyaelomari.healthpack.notification.service.PreferenceService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications/preferences/{patientId}")
@RequiredArgsConstructor
public class PreferenceController {

    private final PreferenceService preferenceService;
    private final PatientAccess patientAccess;

    @GetMapping
    public PreferenceResponse find(@PathVariable UUID patientId) {
        patientAccess.check(patientId, Roles.ADMIN);
        return preferenceService.find(patientId);
    }

    @PutMapping
    public PreferenceResponse set(@PathVariable UUID patientId, @Valid @RequestBody SetPreferenceRequest request) {
        patientAccess.check(patientId, Roles.ADMIN);
        return preferenceService.set(patientId, request);
    }
}
