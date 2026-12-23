package com.yahyaelomari.healthpack.audit.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.audit.domain.Fact;
import com.yahyaelomari.healthpack.audit.service.AuditLog;
import com.yahyaelomari.healthpack.audit.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.audit.support.Facts;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class AuditApiTest extends AbstractIntegrationTest {

    private static final String MY_LOGIN = "login-of-the-patient";

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditLog auditLog;

    @MockitoBean
    private LinkedPatientLookup lookup;

    @BeforeEach
    void iAmThePatient() {
        when(lookup.patientOf(any())).thenReturn(Optional.of(patient));
    }

    @Test
    void anAdministratorSeesWhatHappenedNewestFirst() throws Exception {
        Fact booked = add("appointment.booked", "2099-01-05T09:00:00Z", MY_LOGIN);
        Fact confirmed = add("appointment.confirmed", "2099-01-06T09:00:00Z", "login-7");

        mockMvc.perform(get("/api/v1/audit/entries")
                        .param("patientId", patient.toString())
                        .with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].type").value(contains("appointment.confirmed", "appointment.booked")))
                .andExpect(jsonPath("$.content[0].subject")
                        .value(confirmed.subject().toString()))
                .andExpect(jsonPath("$.content[0].actor").value("login-7"))
                .andExpect(jsonPath("$.content[0].source").value("scheduling-service"))
                .andExpect(jsonPath("$.content[0].correlationId").value(nullValue()))
                .andExpect(
                        jsonPath("$.content[1].subject").value(booked.subject().toString()))
                .andExpect(jsonPath("$.content[1].occurredAt").value("2099-01-05T09:00:00Z"));
    }

    @Test
    void everyFilterNarrowsTheSearch() throws Exception {
        String login = "login-" + UUID.randomUUID();
        add("appointment.booked", "2099-01-05T09:00:00Z", login);
        add("appointment.moved", "2099-01-06T09:00:00Z", login);
        add("appointment.moved", "2099-01-07T09:00:00Z", login);
        add("appointment.moved", "2099-01-06T12:00:00Z", "login-7");

        mockMvc.perform(get("/api/v1/audit/entries")
                        .param("patientId", patient.toString())
                        .param("actor", login)
                        .param("type", "appointment.moved")
                        .param("from", "2099-01-06T09:00:00Z")
                        .param("until", "2099-01-07T09:00:00Z")
                        .with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].occurredAt").value(contains("2099-01-06T09:00:00Z")));
    }

    @Test
    void aFilterThatMakesNoSenseIsRefused() throws Exception {
        mockMvc.perform(get("/api/v1/audit/entries").param("from", "yesterday").with(admin()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/audit/entries").param("size", "101").with(admin()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anAdministratorHasTheLogCheckedAndSeesTheResultLater() throws Exception {
        add("appointment.booked", "2099-01-05T09:00:00Z", MY_LOGIN);

        mockMvc.perform(post("/api/v1/audit/verification").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intact").value(true))
                .andExpect(jsonPath("$.brokenAt").value(nullValue()));
        mockMvc.perform(get("/api/v1/audit/verification").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intact").value(true));
    }

    @Test
    void aPatientGetsTheirHistoryWithoutTheLoginsOfTheStaff() throws Exception {
        Fact booked = add("appointment.booked", "2099-01-05T09:00:00Z", MY_LOGIN);
        Fact confirmed = add("appointment.confirmed", "2099-01-06T09:00:00Z", "login-7");
        Fact missed = add("appointment.missed", "2099-01-07T09:00:00Z", null);

        String csv = mockMvc.perform(
                        get("/api/v1/audit/patients/{id}/export", patient).with(me()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(csv)
                .isEqualToNormalizingNewlines("""
                time,what,record,who
                "2099-01-05T09:00:00Z","appointment.booked","%s","you"
                "2099-01-06T09:00:00Z","appointment.confirmed","%s","the clinic"
                "2099-01-07T09:00:00Z","appointment.missed","%s","automatic"
                """.formatted(booked.subject(), confirmed.subject(), missed.subject()));
    }

    @Test
    void anAdministratorGetsTheLogins() throws Exception {
        add("appointment.confirmed", "2099-01-06T09:00:00Z", "login-7");

        assertThat(mockMvc.perform(get("/api/v1/audit/patients/{id}/export", patient)
                                .with(admin()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .contains("\"login-7\"");
    }

    @Test
    void aLongHistoryIsComplete() throws Exception {
        IntStream.range(0, 501).forEach(number -> add("appointment.moved", "2099-01-06T09:00:00Z", MY_LOGIN));

        assertThat(mockMvc.perform(get("/api/v1/audit/patients/{id}/export", patient)
                                .with(me()))
                        .andReturn()
                        .getResponse()
                        .getContentAsString()
                        .lines()
                        .distinct())
                .hasSize(502);
    }

    @Test
    void someoneElsesHistoryIsRefused() throws Exception {
        mockMvc.perform(get("/api/v1/audit/patients/{id}/export", UUID.randomUUID())
                        .with(me()))
                .andExpect(status().isForbidden());
    }

    private Fact add(String type, String time, String actor) {
        Fact fact = Facts.of(type, time, patient, actor);
        auditLog.append(fact);
        return fact;
    }

    private static RequestPostProcessor me() {
        return jwt().jwt(token -> token.subject(MY_LOGIN)).authorities(new SimpleGrantedAuthority("ROLE_PATIENT"));
    }

    private static RequestPostProcessor admin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
