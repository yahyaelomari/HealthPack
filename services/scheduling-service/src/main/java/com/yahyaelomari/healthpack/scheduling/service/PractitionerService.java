package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.scheduling.api.dto.PractitionerResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.RegisterPractitionerRequest;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.event.PractitionerFacts;
import com.yahyaelomari.healthpack.scheduling.exception.DuplicateNpiException;
import com.yahyaelomari.healthpack.scheduling.exception.PractitionerNotFoundException;
import com.yahyaelomari.healthpack.scheduling.mapper.PractitionerMapper;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class PractitionerService {

    private final PractitionerRepository practitionerRepository;
    private final PractitionerMapper practitionerMapper;
    private final PractitionerFacts facts;

    public PractitionerResponse register(RegisterPractitionerRequest request) {
        Practitioner practitioner = Practitioner.builder()
                .npi(request.npi())
                .fullName(request.fullName())
                .specialty(request.specialty())
                .build();

        Practitioner registered = saveOrThrowIfNpiTaken(practitioner);
        facts.registered(registered);
        return practitionerMapper.toResponse(registered);
    }

    // The unique constraint decides, not a lookup first: two concurrent registrations can't both win.
    // saveAndFlush makes the violation surface here instead of at commit, after this method returns.
    private Practitioner saveOrThrowIfNpiTaken(Practitioner practitioner) {
        try {
            return practitionerRepository.saveAndFlush(practitioner);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uk_practitioner_npi")) {
                throw new DuplicateNpiException(e);
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public PractitionerResponse findById(UUID id) {
        return practitionerMapper.toResponse(getOrThrow(id));
    }

    @Transactional(readOnly = true)
    public Page<PractitionerResponse> search(Specialty specialty, Pageable pageable) {
        Page<Practitioner> found = specialty == null
                ? practitionerRepository.findAll(pageable)
                : practitionerRepository.findBySpecialty(specialty, pageable);
        return found.map(practitionerMapper::toResponse);
    }

    private Practitioner getOrThrow(UUID id) {
        return practitionerRepository.findById(id)
                .orElseThrow(() -> new PractitionerNotFoundException(id));
    }
}
