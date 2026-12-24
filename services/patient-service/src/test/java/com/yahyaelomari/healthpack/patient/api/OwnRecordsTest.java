package com.yahyaelomari.healthpack.patient.api;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.NotYourRecordException;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.patient.service.PatientFhirService;
import com.yahyaelomari.healthpack.patient.service.PatientService;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** A patient who asks for another patient gets a 403, and nothing is read first. */
@WebMvcTest(PatientController.class)
@AutoConfigureMockMvc(addFilters = false)
class OwnRecordsTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PatientService patientService;

    @MockitoBean
    private PatientFhirService patientFhirService;

    @MockitoBean
    private PatientAccess patientAccess;

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/patients/{id}", "/api/v1/patients/{id}/fhir"})
    void someoneElsesRecordIsA403(String path) throws Exception {
        UUID someoneElse = UUID.randomUUID();
        doThrow(new NotYourRecordException()).when(patientAccess).check(someoneElse, Roles.PRACTITIONER, Roles.ADMIN);

        mockMvc.perform(get(path, someoneElse))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        verifyNoInteractions(patientService, patientFhirService);
    }
}
