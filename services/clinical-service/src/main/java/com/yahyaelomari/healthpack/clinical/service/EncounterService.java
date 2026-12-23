package com.yahyaelomari.healthpack.clinical.service;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.clinical.api.dto.EncounterResponse;
import com.yahyaelomari.healthpack.clinical.api.dto.OpenEncounterRequest;
import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.exception.EncounterClosedException;
import com.yahyaelomari.healthpack.clinical.exception.EncounterNotFoundException;
import com.yahyaelomari.healthpack.clinical.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.clinical.grpc.PatientClient;
import com.yahyaelomari.healthpack.clinical.mapper.EncounterMapper;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;


@Service
@Transactional
@RequiredArgsConstructor
public class EncounterService {

    private final EncounterRepository encounterRepository;
    private final EncounterMapper encounterMapper;
    private final PatientClient patientClient;


    // No transaction here: the gRPC patient check must not hold a database connection. save() runs in its own.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public EncounterResponse open(OpenEncounterRequest request) {

        requireActive(request.patientId());

        Encounter encounter = Encounter.builder()
                .patientId(request.patientId())
                .practitionerId(request.practitionerId())
                .appointmentId(request.appointmentId())
                .type(request.type())
                .startedAt(request.startedAt())
                .reason(request.reason())
                .build();

        return encounterMapper.toResponse(encounterRepository.save(encounter));
    }

    @Transactional(readOnly = true)
    public EncounterResponse findById(UUID id) {
        return encounterMapper.toResponse(getOrThrow(id));
    }

    @Transactional(readOnly = true)
    public Page<EncounterResponse> findByPatientId(UUID patientId, Pageable pageable) {
        return encounterRepository.findByPatientId(patientId, pageable).map(encounterMapper::toResponse);
    }

    public EncounterResponse finish(UUID id, Instant endedAt) {
        Encounter encounter = getOpenOrThrow(id);
        encounter.finish(endedAt);
        return encounterMapper.toResponse(encounterRepository.save(encounter));
    }

    public EncounterResponse cancel(UUID id, String reason) {
        Encounter encounter = getOpenOrThrow(id);
        encounter.cancel(reason);
        return encounterMapper.toResponse(encounterRepository.save(encounter));
    }

    //HELPERS
    private void requireActive(UUID patientId) {
        switch (patientClient.stateOf(patientId)) {
            case MISSING -> throw new PatientNotFoundException(patientId);
            case CLOSED -> throw new StatusConflictException("Patient " + patientId + " is no longer active");
            case ACTIVE -> {} // go on
        }
    }

    private Encounter getOrThrow(UUID id) {
        return encounterRepository.findById(id).orElseThrow(()-> new EncounterNotFoundException(id));
    }

    private Encounter getOpenOrThrow(UUID id) {
        Encounter encounter = getOrThrow(id);
        if (!encounter.isOpen()) {
            throw new EncounterClosedException(id);
        }
        return encounter;
    }

}
