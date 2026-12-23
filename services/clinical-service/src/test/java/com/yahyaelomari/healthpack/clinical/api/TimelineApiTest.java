package com.yahyaelomari.healthpack.clinical.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.clinical.domain.Condition;
import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.domain.LabOutcome;
import com.yahyaelomari.healthpack.clinical.domain.LabReport;
import com.yahyaelomari.healthpack.clinical.domain.Observation;
import com.yahyaelomari.healthpack.clinical.repository.ConditionRepository;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.clinical.repository.LabReportRepository;
import com.yahyaelomari.healthpack.clinical.repository.ObservationRepository;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional // each test is rolled back
class TimelineApiTest extends AbstractIntegrationTest {

    private static final Instant NINE = Instant.parse("2026-01-12T09:00:00Z");

    private final UUID me = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EncounterRepository encounters;

    @Autowired
    private ObservationRepository observations;

    @Autowired
    private ConditionRepository conditions;

    @Autowired
    private LabReportRepository labReports;

    @MockitoBean
    private LinkedPatientLookup lookup;

    @BeforeEach
    void iAmAPatient() {
        when(lookup.patientOf(any())).thenReturn(Optional.of(me));
    }

    @Test
    void visitsAndWhatWasFoundInThemAreOneListNewestFirst() throws Exception {
        Encounter visit = visit(me, NINE);
        weight(visit, NINE.plusSeconds(300));
        Condition headache = headache(visit, NINE.plusSeconds(600));
        visit(me, NINE.plusSeconds(86_400));

        mockMvc.perform(myTimeline())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].kind").value(contains("VISIT", "CONDITION", "OBSERVATION", "VISIT")))
                .andExpect(jsonPath("$.content[1].id").value(headache.getId().toString()))
                .andExpect(
                        jsonPath("$.content[1].encounterId").value(visit.getId().toString()))
                .andExpect(jsonPath("$.content[1].status").value("ACTIVE"))
                .andExpect(jsonPath("$.content[1].code").value("R51.9"))
                .andExpect(jsonPath("$.content[1].value").value(nullValue()))
                .andExpect(jsonPath("$.content[2].text").value("Body weight"))
                .andExpect(jsonPath("$.content[2].value").value(70.5))
                .andExpect(jsonPath("$.content[2].unit").value("kg"))
                .andExpect(jsonPath("$.content[2].status").value(nullValue()))
                .andExpect(jsonPath("$.content[3].id").value(visit.getId().toString()))
                .andExpect(jsonPath("$.content[3].happenedAt").value("2026-01-12T09:00:00Z"))
                .andExpect(jsonPath("$.content[3].visitType").value("AMBULATORY"))
                .andExpect(jsonPath("$.content[3].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.content[3].text").value("headache"));
    }

    @Test
    void theLongestOfficialTextFits() throws Exception {
        String text = "x".repeat(228); // S06.816D in ICD-10-CM
        conditions.saveAndFlush(Condition.builder()
                .encounterId(visit(me, NINE).getId())
                .code("S06.816D")
                .display(text)
                .recordedAt(NINE.plusSeconds(600))
                .build());

        mockMvc.perform(myTimeline()).andExpect(jsonPath("$.content[0].text").value(text));
    }

    @Test
    void aCancelledVisitIsLeftOutWithEverythingInIt() throws Exception {
        Encounter visit = visit(me, NINE);
        weight(visit, NINE.plusSeconds(300));
        headache(visit, NINE.plusSeconds(600));
        visit.cancel("opened for the wrong patient");
        encounters.saveAndFlush(visit);

        mockMvc.perform(myTimeline())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void aLabReportIsOneLineThatSaysHowItWent() throws Exception {
        Encounter visit = visit(me, NINE);
        LabReport report = metabolicPanel(visit, NINE.plusSeconds(7200), LabOutcome.CRITICAL);

        mockMvc.perform(myTimeline().param("kind", "LAB_REPORT"))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(
                        jsonPath("$.content[0].id").value(report.getLabOrderId().toString()))
                .andExpect(
                        jsonPath("$.content[0].encounterId").value(visit.getId().toString()))
                .andExpect(jsonPath("$.content[0].happenedAt").value("2026-01-12T11:00:00Z"))
                .andExpect(jsonPath("$.content[0].status").value("CRITICAL"))
                .andExpect(jsonPath("$.content[0].code").value("24321-2"))
                .andExpect(jsonPath("$.content[0].text").value("Basic metabolic panel"))
                .andExpect(jsonPath("$.content[0].value").value(nullValue()));
    }

    @Test
    void aLabReportStaysWhenItsVisitIsCancelled() throws Exception {
        Encounter visit = visit(me, NINE);
        metabolicPanel(visit, NINE.plusSeconds(7200), null);
        visit.cancel("opened twice");
        encounters.saveAndFlush(visit);

        mockMvc.perform(myTimeline())
                .andExpect(jsonPath("$.content[*].kind").value(contains("LAB_REPORT")))
                .andExpect(jsonPath("$.content[0].status").value(nullValue()));
    }

    @Test
    void someoneElsesVisitsAreNotInIt() throws Exception {
        weight(visit(UUID.randomUUID(), NINE), NINE.plusSeconds(300));

        mockMvc.perform(myTimeline()).andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void someoneElsesTimelineIsRefused() throws Exception {
        mockMvc.perform(timelineOf(UUID.randomUUID())).andExpect(status().isForbidden());
    }

    @Test
    void onlyTheKindsThatWereAskedForAreShown() throws Exception {
        Encounter visit = visit(me, NINE);
        weight(visit, NINE.plusSeconds(300));
        headache(visit, NINE.plusSeconds(600));

        mockMvc.perform(myTimeline().param("kind", "OBSERVATION"))
                .andExpect(jsonPath("$.content[*].kind").value(contains("OBSERVATION")));
        mockMvc.perform(myTimeline().param("kind", "OBSERVATION", "CONDITION"))
                .andExpect(jsonPath("$.content[*].kind").value(contains("CONDITION", "OBSERVATION")));
        mockMvc.perform(myTimeline().param("kind", "GOSSIP")).andExpect(status().isBadRequest());
    }

    @Test
    void aLongTimelineComesInPages() throws Exception {
        Encounter visit = visit(me, NINE);
        weight(visit, NINE.plusSeconds(300));
        headache(visit, NINE.plusSeconds(600));

        mockMvc.perform(myTimeline().param("size", "2").param("page", "1"))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].kind").value(contains("VISIT")));
    }

    private MockHttpServletRequestBuilder myTimeline() {
        return timelineOf(me);
    }

    private static MockHttpServletRequestBuilder timelineOf(UUID patientId) {
        return get("/api/v1/timeline")
                .param("patientId", patientId.toString())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_PATIENT")));
    }

    private Encounter visit(UUID patientId, Instant start) {
        return encounters.saveAndFlush(Encounter.builder()
                .patientId(patientId)
                .practitionerId(UUID.randomUUID())
                .type(EncounterType.AMBULATORY)
                .startedAt(start)
                .reason("headache")
                .build());
    }

    private void weight(Encounter visit, Instant time) {
        observations.saveAndFlush(Observation.builder()
                .encounterId(visit.getId())
                .code("29463-7")
                .display("Body weight")
                .value(new BigDecimal("70.5"))
                .unit("kg")
                .recordedAt(time)
                .build());
    }

    private LabReport metabolicPanel(Encounter visit, Instant time, LabOutcome outcome) {
        return labReports.saveAndFlush(LabReport.builder()
                .labOrderId(UUID.randomUUID())
                .encounterId(visit.getId())
                .code("24321-2")
                .display("Basic metabolic panel")
                .outcome(outcome)
                .reportedAt(time)
                .build());
    }

    private Condition headache(Encounter visit, Instant time) {
        return conditions.saveAndFlush(Condition.builder()
                .encounterId(visit.getId())
                .code("R51.9")
                .display("Headache")
                .recordedAt(time)
                .build());
    }
}
