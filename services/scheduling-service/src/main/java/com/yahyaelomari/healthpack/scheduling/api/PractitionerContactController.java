package com.yahyaelomari.healthpack.scheduling.api;

import com.yahyaelomari.healthpack.scheduling.api.dto.PractitionerContactResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.SetPractitionerContactRequest;
import com.yahyaelomari.healthpack.scheduling.service.PractitionerContactService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** For administrators. It is not part of the practitioner itself, because every patient can read that. */
@RestController
@RequestMapping("/api/v1/practitioners/{id}/contact")
@RequiredArgsConstructor
public class PractitionerContactController {

    private final PractitionerContactService contacts;

    @GetMapping
    public PractitionerContactResponse find(@PathVariable UUID id) {
        return contacts.find(id);
    }

    /** From now on alerts go there. The old address is not kept. */
    @PutMapping
    public PractitionerContactResponse set(
            @PathVariable UUID id, @Valid @RequestBody SetPractitionerContactRequest request) {
        return contacts.set(id, request);
    }
}
