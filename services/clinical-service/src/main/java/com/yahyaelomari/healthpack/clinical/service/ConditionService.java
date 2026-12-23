package com.yahyaelomari.healthpack.clinical.service;

import com.yahyaelomari.healthpack.clinical.api.dto.ConditionResponse;
import com.yahyaelomari.healthpack.clinical.api.dto.DiagnoseRequest;
import com.yahyaelomari.healthpack.clinical.domain.Condition;
import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.event.EncounterFacts;
import com.yahyaelomari.healthpack.clinical.exception.ConditionNotFoundException;
import com.yahyaelomari.healthpack.clinical.exception.EncounterClosedException;
import com.yahyaelomari.healthpack.clinical.exception.EncounterNotFoundException;
import com.yahyaelomari.healthpack.clinical.mapper.ConditionMapper;
import com.yahyaelomari.healthpack.clinical.repository.ConditionRepository;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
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
public class ConditionService {

    private final ConditionRepository conditionRepository;
    private final EncounterRepository encounterRepository;
    private final ConditionMapper conditionMapper;
    private final EncounterFacts facts;
    private final CodeLookup codes;
    private final TransactionOperations transaction;

    // No transaction here: looking up the code must not hold a database connection. Only the save has one.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ConditionResponse diagnose(UUID encounterId, DiagnoseRequest request) {
        CodedConcept diagnosis = codes.require(ConceptCategory.DIAGNOSIS, request.code());
        return transaction.execute(status -> save(encounterId, diagnosis, request));
    }

    private ConditionResponse save(UUID encounterId, CodedConcept diagnosis, DiagnoseRequest request) {
        Encounter encounter = getOpenOrThrow(encounterId);

        Condition condition = Condition.builder()
                .encounterId(encounterId)
                .code(diagnosis.code())
                .display(diagnosis.display())
                .onsetDate(request.onsetDate())
                .recordedAt(request.recordedAt())
                .build();

        Condition diagnosed = conditionRepository.save(condition);
        facts.diagnosed(diagnosed, encounter);
        return conditionMapper.toResponse(diagnosed);
    }

    @Transactional(readOnly = true)
    public List<ConditionResponse> findByEncounterId(UUID encounterId) {
        if (!encounterRepository.existsById(encounterId)) {
            throw new EncounterNotFoundException(encounterId);
        }
        return conditionRepository.findByEncounterId(encounterId).stream()
                .map(conditionMapper::toResponse)
                .toList();
    }

    public ConditionResponse resolve(UUID id) {
        Condition condition = conditionRepository.findById(id)
                .orElseThrow(() -> new ConditionNotFoundException(id));
        condition.resolve();
        Condition resolved = conditionRepository.saveAndFlush(condition);
        // A foreign key makes sure that the visit is there
        facts.resolved(resolved, encounterRepository.findById(resolved.getEncounterId()).orElseThrow());
        return conditionMapper.toResponse(resolved);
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