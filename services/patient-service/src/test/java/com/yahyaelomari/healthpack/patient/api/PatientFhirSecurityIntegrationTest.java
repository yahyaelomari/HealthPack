package com.yahyaelomari.healthpack.patient.api;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.patient.domain.ContactInfo;
import com.yahyaelomari.healthpack.patient.domain.Gender;
import com.yahyaelomari.healthpack.patient.domain.Patient;
import com.yahyaelomari.healthpack.patient.repository.PatientRepository;
import com.yahyaelomari.healthpack.patient.support.AbstractIntegrationTest;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/** The FHIR endpoint with the real security filter chain on: no token is a 401, a practitioner's JWT gets the resource. */
@SpringBootTest
@AutoConfigureMockMvc
class PatientFhirSecurityIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PatientRepository patientRepository;

    @Test
    void exportAsFhirReturns401WithoutAJwt() throws Exception {
        mockMvc.perform(get("/api/v1/patients/{id}/fhir", UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    @Test
    void exportAsFhirReturns200ToAPractitioner() throws Exception {
        Patient saved = patientRepository.saveAndFlush(Patient.builder().today(LocalDate.now())
                .mrn("P-2026-" + UUID.randomUUID().toString().substring(0, 6))
                .firstName("Ada")
                .lastName("Testperson")
                .birthDate(LocalDate.of(1985, 3, 14))
                .gender(Gender.FEMALE)
                .contact(ContactInfo.builder().email("ada@example.test").build())
                .build());

        mockMvc.perform(get("/api/v1/patients/{id}/fhir", saved.getId()).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_PRACTITIONER"))))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/fhir+json"))
                .andExpect(content().string(containsString("urn:healthpack:mrn")));
    }
}
