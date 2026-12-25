package com.yahyaelomari.healthpack.clinical.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.clinical.config.ClinicClockConfig;
import com.yahyaelomari.healthpack.clinical.service.ConditionService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** It is 0:19 on 5 January in Paris, and still 4 January in UTC, which is what the server's own clock says. */
@WebMvcTest(ConditionController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(ClinicClockConfig.class)
class JustAfterMidnightTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EncounterAccess encounterAccess;

    @MockitoBean
    private ConditionService conditionService;

    @Test
    void anIllnessCanHaveBegunToday() throws Exception {
        diagnoseSince("2099-01-05").andExpect(status().isCreated());
        verify(conditionService).diagnose(any(), any());
    }

    @Test
    void anIllnessCannotBeginTomorrow() throws Exception {
        diagnoseSince("2099-01-06").andExpect(status().isBadRequest());
        verifyNoInteractions(conditionService);
    }

    private ResultActions diagnoseSince(String onset) throws Exception {
        return mockMvc.perform(post("/api/v1/encounters/{encounterId}/conditions", UUID.randomUUID())
                .contentType("application/json")
                .content("""
                        {"code": "I10", "onsetDate": "%s", "recordedAt": "2099-01-04T23:18:00Z"}
                        """.formatted(onset)));
    }

    @TestConfiguration
    static class At019 {

        @Bean
        @Primary
        Clock justAfterMidnight() {
            return Clock.fixed(Instant.parse("2099-01-04T23:19:00Z"), ZoneId.of("Europe/Paris"));
        }
    }
}
