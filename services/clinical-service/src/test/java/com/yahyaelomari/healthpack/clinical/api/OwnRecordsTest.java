package com.yahyaelomari.healthpack.clinical.api;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.clinical.api.dto.EncounterResponse;
import com.yahyaelomari.healthpack.clinical.domain.EncounterStatus;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.service.ConditionService;
import com.yahyaelomari.healthpack.clinical.service.EncounterService;
import com.yahyaelomari.healthpack.clinical.service.ObservationService;
import com.yahyaelomari.healthpack.common.security.NotYourRecordException;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** What a patient gets when a visit is not theirs. */
@WebMvcTest({EncounterController.class, ObservationController.class, ConditionController.class})
@Import(EncounterAccess.class)
@AutoConfigureMockMvc(addFilters = false)
class OwnRecordsTest {

    private static final UUID SOMEONE_ELSE = UUID.randomUUID();
    private static final UUID THEIR_ENCOUNTER = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EncounterService encounterService;

    @MockitoBean
    private ObservationService observationService;

    @MockitoBean
    private ConditionService conditionService;

    @MockitoBean
    private PatientAccess patientAccess;

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/api/v1/encounters/{id}",
                "/api/v1/encounters/{id}/observations",
                "/api/v1/encounters/{id}/conditions"
            })
    void theirVisitLooksLikeOneThatDoesNotExist(String path) throws Exception {
        when(encounterService.findById(THEIR_ENCOUNTER)).thenReturn(encounterOf(SOMEONE_ELSE));
        when(patientAccess.allows(SOMEONE_ELSE, Roles.PRACTITIONER)).thenReturn(false);

        mockMvc.perform(get(path, THEIR_ENCOUNTER)).andExpect(status().isNotFound());
        verifyNoInteractions(observationService, conditionService);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/api/v1/encounters/{id}",
                "/api/v1/encounters/{id}/observations",
                "/api/v1/encounters/{id}/conditions"
            })
    void aPatientReadsTheirOwnVisit(String path) throws Exception {
        UUID me = UUID.randomUUID();
        UUID mine = UUID.randomUUID();
        when(encounterService.findById(mine)).thenReturn(encounterOf(me));
        when(patientAccess.allows(me, Roles.PRACTITIONER)).thenReturn(true);

        mockMvc.perform(get(path, mine)).andExpect(status().isOk());
    }

    @Test
    void theirVisitsCannotBeListed() throws Exception {
        doThrow(new NotYourRecordException()).when(patientAccess).check(SOMEONE_ELSE, Roles.PRACTITIONER);

        mockMvc.perform(get("/api/v1/encounters").param("patientId", SOMEONE_ELSE.toString()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(encounterService);
    }

    private static EncounterResponse encounterOf(UUID patientId) {
        return new EncounterResponse(
                THEIR_ENCOUNTER,
                patientId,
                UUID.randomUUID(),
                null,
                EncounterType.AMBULATORY,
                EncounterStatus.IN_PROGRESS,
                Instant.EPOCH,
                null,
                null,
                null,
                Instant.EPOCH,
                Instant.EPOCH,
                0);
    }
}
