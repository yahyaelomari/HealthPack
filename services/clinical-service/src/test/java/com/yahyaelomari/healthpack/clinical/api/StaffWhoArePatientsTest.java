package com.yahyaelomari.healthpack.clinical.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.yahyaelomari.healthpack.clinical.api.dto.EncounterResponse;
import com.yahyaelomari.healthpack.clinical.config.SecurityConfig;
import com.yahyaelomari.healthpack.clinical.service.EncounterService;
import com.yahyaelomari.healthpack.clinical.service.TimelineService;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Someone who works here can be a patient too, with the same login. The rule for the endpoint lets them in as a patient,
 * and then their other role must not open everyone's records.
 */
@WebMvcTest({EncounterController.class, TimelineController.class})
@Import({SecurityConfig.class, PatientAccess.class, EncounterAccess.class})
class StaffWhoArePatientsTest {

    private static final UUID OWN = UUID.randomUUID();
    private static final UUID SOMEONE_ELSE = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LinkedPatientLookup logins;

    @MockitoBean
    private EncounterService encounters;

    @MockitoBean
    private TimelineService timeline;

    @BeforeEach
    void theirLoginIsLinkedToTheirOwnRecord() {
        when(logins.patientOf(any())).thenReturn(Optional.of(OWN));
        EncounterResponse theirs = mock(EncounterResponse.class);
        when(theirs.patientId()).thenReturn(SOMEONE_ELSE);
        when(encounters.findById(any())).thenReturn(theirs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "PHARMACIST", "LAB"})
    void theirWorkOpensNothingHere(String role) throws Exception {
        assertThat(status("/api/v1/encounters?patientId={id}", OWN, role)).isEqualTo(200);
        assertThat(status("/api/v1/encounters?patientId={id}", SOMEONE_ELSE, role))
                .isEqualTo(403);
        assertThat(status("/api/v1/timeline?patientId={id}", OWN, role)).isEqualTo(200);
        assertThat(status("/api/v1/timeline?patientId={id}", SOMEONE_ELSE, role))
                .isEqualTo(403);
        assertThat(status("/api/v1/encounters/{id}", UUID.randomUUID(), role)).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRACTITIONER"})
    void theirWorkStillCountsWhereItShould(String role) throws Exception {
        assertThat(status("/api/v1/encounters?patientId={id}", SOMEONE_ELSE, role))
                .isEqualTo(200);
        assertThat(status("/api/v1/timeline?patientId={id}", SOMEONE_ELSE, role))
                .isEqualTo(200);
        assertThat(status("/api/v1/encounters/{id}", SOMEONE_ELSE, role)).isEqualTo(200);
    }

    private int status(String path, UUID id, String role) throws Exception {
        return mockMvc.perform(get(path, id)
                        .with(jwt().authorities(
                                        new SimpleGrantedAuthority("ROLE_PATIENT"),
                                        new SimpleGrantedAuthority("ROLE_" + role))))
                .andReturn()
                .getResponse()
                .getStatus();
    }
}
