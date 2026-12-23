package com.yahyaelomari.healthpack.notification.api;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.notification.api.dto.PushKeyResponse;
import com.yahyaelomari.healthpack.notification.api.dto.PushSubscriptionResponse;
import com.yahyaelomari.healthpack.notification.api.dto.SubscribeRequest;
import com.yahyaelomari.healthpack.notification.service.PushSubscriptionService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/push-subscriptions")
@RequiredArgsConstructor
public class PushSubscriptionController {

    private final PushSubscriptionService subscriptions;
    private final PatientAccess patientAccess;

    @GetMapping("/key")
    public PushKeyResponse key() {
        return subscriptions.key();
    }

    /** Safe to repeat: a browser that is already known keeps its ID. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PushSubscriptionResponse subscribe(@Valid @RequestBody SubscribeRequest request) {
        patientAccess.check(request.patientId());
        return subscriptions.subscribe(request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(@PathVariable UUID id) {
        subscriptions.unsubscribe(id);
    }
}
