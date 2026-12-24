package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.scheduling.api.dto.PractitionerContactResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.SetPractitionerContactRequest;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.event.PractitionerFacts;
import com.yahyaelomari.healthpack.scheduling.exception.PractitionerNotFoundException;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Where practitioners can be reached at work. */
@Service
@Transactional
@RequiredArgsConstructor
public class PractitionerContactService {

    private final PractitionerRepository practitioners;
    private final PractitionerFacts facts;

    @Transactional(readOnly = true)
    public PractitionerContactResponse find(UUID id) {
        return PractitionerContactResponse.of(
                practitioners.findById(id).orElseThrow(() -> new PractitionerNotFoundException(id)));
    }

    public PractitionerContactResponse set(UUID id, SetPractitionerContactRequest request) {
        // Two administrators at the same moment: the second waits, and the last one counts
        Practitioner practitioner =
                practitioners.findAndHoldById(id).orElseThrow(() -> new PractitionerNotFoundException(id));
        if (practitioner.reachAt(request.email(), request.phone())) {
            facts.contactChanged(practitioner);
        }
        return PractitionerContactResponse.of(practitioner);
    }
}
