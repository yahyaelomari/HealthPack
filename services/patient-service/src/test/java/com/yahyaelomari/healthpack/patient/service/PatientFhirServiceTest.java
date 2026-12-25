package com.yahyaelomari.healthpack.patient.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ca.uhn.fhir.context.FhirContext;
import com.yahyaelomari.healthpack.patient.domain.ContactInfo;
import com.yahyaelomari.healthpack.patient.domain.Gender;
import com.yahyaelomari.healthpack.patient.domain.Patient;
import com.yahyaelomari.healthpack.patient.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.patient.mapper.PatientFhirMapper;
import com.yahyaelomari.healthpack.patient.repository.PatientRepository;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Real FhirContext and mapper; only the repository is mocked, so the JSON asserted is what HAPI really encodes. */
class PatientFhirServiceTest {

    private static final FhirContext FHIR_CONTEXT = FhirContext.forR4();

    private PatientRepository patientRepository;
    private PatientFhirService patientFhirService;

    @BeforeEach
    void setUp() {
        patientRepository = mock(PatientRepository.class);
        patientFhirService = new PatientFhirService(patientRepository, new PatientFhirMapper(), FHIR_CONTEXT);
    }

    @Test
    void unknownIdThrowsPatientNotFoundException() {
        UUID id = UUID.randomUUID();
        when(patientRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> patientFhirService.exportAsFhirJson(id))
                .isInstanceOf(PatientNotFoundException.class)
                .hasMessageContaining(id.toString());
    }

    @Test
    void knownIdReturnsRealFhirJsonWithResourceTypeMrnAndBirthDate() {
        UUID id = UUID.randomUUID();
        var patient = Patient.builder().today(LocalDate.now())
                .mrn("P-2026-000001")
                .firstName("John")
                .lastName("Doe")
                .birthDate(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .contact(ContactInfo.builder().email("john@example.com").build())
                .build();
        when(patientRepository.findById(id)).thenReturn(Optional.of(patient));

        String json = patientFhirService.exportAsFhirJson(id);

        assertThat(json)
                .contains("\"resourceType\":\"Patient\"")
                .contains("\"system\":\"urn:healthpack:mrn\"")
                .contains("\"value\":\"P-2026-000001\"")
                .contains("\"birthDate\":\"1990-01-01\"");
    }
}
