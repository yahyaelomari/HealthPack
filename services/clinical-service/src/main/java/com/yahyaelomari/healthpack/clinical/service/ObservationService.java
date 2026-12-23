package com.yahyaelomari.healthpack.clinical.service;

import com.yahyaelomari.healthpack.clinical.api.dto.ObservationResponse;
import com.yahyaelomari.healthpack.clinical.api.dto.RecordObservationRequest;
import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.domain.Observation;
import com.yahyaelomari.healthpack.clinical.event.EncounterFacts;
import com.yahyaelomari.healthpack.clinical.exception.EncounterClosedException;
import com.yahyaelomari.healthpack.clinical.exception.EncounterNotFoundException;
import com.yahyaelomari.healthpack.clinical.mapper.ObservationMapper;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.clinical.repository.ObservationRepository;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class ObservationService {

    private final ObservationRepository observationRepository;
    private final EncounterRepository encounterRepository;
    private final ObservationMapper observationMapper;
    private final EncounterFacts facts;
    private final CodeLookup codes;
    private final TransactionOperations transaction;

    // No transaction here: looking up the code must not hold a database connection. Only the save has one.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ObservationResponse record(UUID encounterId, RecordObservationRequest request) {
        CodedConcept measured = codes.require(ConceptCategory.MEASUREMENT, request.code());
        return transaction.execute(status -> save(encounterId, measured, request));
    }

    private ObservationResponse save(UUID encounterId, CodedConcept measured, RecordObservationRequest request) {
        Encounter encounter = getOpenOrThrow(encounterId);

        Observation observation = Observation.builder()
                .encounterId(encounterId)
                .code(measured.code())
                .display(measured.display())
                .value(request.value())
                .unit(request.unit())
                .recordedAt(request.recordedAt())
                .build();

        Observation recorded = observationRepository.save(observation);
        facts.recorded(recorded, encounter);
        return observationMapper.toResponse(recorded);
    }


    @Transactional(readOnly = true)
    public List<ObservationResponse> findByEncounterId(UUID encounterId) {
        if (!encounterRepository.existsById(encounterId)) {
            throw new EncounterNotFoundException(encounterId);
        }
        return observationRepository.findByEncounterId(encounterId).stream()
                .map(observationMapper::toResponse)
                .toList();
    }

    private Encounter getOpenOrThrow(UUID encounterId) {
        Encounter encounter = encounterRepository.findAndHoldById(encounterId)
                .orElseThrow(() -> new EncounterNotFoundException(encounterId));
        if (!encounter.isOpen()) {
            throw new EncounterClosedException(encounterId);
        }
        return encounter;
    }
}
