package com.yahyaelomari.healthpack.clinical.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.clinical.grpc.PatientClient;
import com.yahyaelomari.healthpack.clinical.grpc.PatientState;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Found by OWASP ZAP: JSON can hold the null character, and no text in PostgreSQL can. */
@SpringBootTest
@AutoConfigureMockMvc
class UnstorableTextTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EncounterRepository encounters;

    @MockitoBean
    private PatientClient patients;

    @Test
    void isRefusedWithAReasonAndNothingIsSaved() throws Exception {
        UUID patientId = UUID.randomUUID();
        when(patients.stateOf(any())).thenReturn(PatientState.ACTIVE);

        mockMvc.perform(post("/api/v1/encounters")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_PRACTITIONER")))
                        .contentType("application/json")
                        .content("""
                                {
                                  "patientId": "%s",
                                  "practitionerId": "%s",
                                  "type": "AMBULATORY",
                                  "startedAt": "2026-01-01T10:00:00Z",
                                  "reason": "head\\u0000ache"
                                }
                                """.formatted(patientId, UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The text contains a character that can't be saved"));

        assertThat(encounters.findByPatientId(patientId, Pageable.ofSize(1))).isEmpty();
    }
}
