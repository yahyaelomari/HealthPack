package com.yahyaelomari.healthpack.patient.service;

import ca.uhn.fhir.context.FhirContext;
import com.yahyaelomari.healthpack.patient.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.patient.mapper.PatientFhirMapper;
import com.yahyaelomari.healthpack.patient.repository.PatientRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads one patient as a FHIR R4 Patient resource, encoded as JSON.
 * Kept apart from {@link PatientService} so the FHIR representation can grow
 * without touching the core patient operations.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PatientFhirService {

    private final PatientRepository patientRepository;
    private final PatientFhirMapper patientFhirMapper;
    private final FhirContext fhirContext;

    public String exportAsFhirJson(UUID id) {
        var patient = patientRepository.findById(id).orElseThrow(() -> new PatientNotFoundException(id));
        return fhirContext.newJsonParser().encodeResourceToString(patientFhirMapper.toFhir(patient));
    }
}
