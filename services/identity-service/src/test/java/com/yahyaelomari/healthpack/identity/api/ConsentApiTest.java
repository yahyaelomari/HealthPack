package com.yahyaelomari.healthpack.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.identity.domain.LinkType;
import com.yahyaelomari.healthpack.identity.domain.UserLink;
import com.yahyaelomari.healthpack.identity.repository.UserLinkRepository;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** From the request to the database, with nothing replaced: the links are this service's own. */
@SpringBootTest
@AutoConfigureMockMvc
class ConsentApiTest extends AbstractIntegrationTest {

    private static final String CONSENTS = "/api/v1/consents";
    private static final String HISTORY = CONSENTS + "/history";
    private static final String ASSISTANT = CONSENTS + "/AI_ASSISTANT";

    private final UUID patient = UUID.randomUUID();
    private final String login = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserLinkRepository links;

    @Autowired
    private JdbcClient jdbc;

    private UserLink link;

    @BeforeEach
    void theLoginStandsForThePatient() {
        link = links.save(new UserLink(login, LinkType.PATIENT, patient));
    }

    @AfterEach
    void leaveNothingBehind() {
        links.deleteAll();
        jdbc.sql("DELETE FROM consent").update();
        jdbc.sql("DELETE FROM outbox_event").update();
    }

    @Test
    void nothingIsAllowedUntilThePatientSaysSo() throws Exception {
        state().andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].scope").value("AI_ASSISTANT"))
                .andExpect(jsonPath("$[0].granted").value(false))
                .andExpect(jsonPath("$[0].since").isEmpty());
        history().andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void aPatientAllowsItTakesItBackAndAllowsItAgain() throws Exception {
        String first = read(
                allow().andExpect(status().isOk())
                        .andExpect(jsonPath("$.scope").value("AI_ASSISTANT"))
                        .andExpect(jsonPath("$.granted").value(true)),
                "$.since");
        state().andExpect(jsonPath("$[0].granted").value(true))
                .andExpect(jsonPath("$[0].since").value(first));

        takeBack().andExpect(status().isNoContent()).andExpect(content().string(""));
        state().andExpect(jsonPath("$[0].granted").value(false))
                .andExpect(jsonPath("$[0].since").isNotEmpty());

        String second = read(allow().andExpect(jsonPath("$.granted").value(true)), "$.since");
        state().andExpect(jsonPath("$[0].granted").value(true))
                .andExpect(jsonPath("$[0].since").value(second));

        history()
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].grantedAt").value(second))
                .andExpect(jsonPath("$.content[0].withdrawnAt").isEmpty())
                .andExpect(jsonPath("$.content[1].grantedAt").value(first))
                .andExpect(jsonPath("$.content[1].withdrawnAt").isNotEmpty());
        assertThat(factsAbout(patient)).containsExactly("consent.granted", "consent.withdrawn", "consent.granted");
    }

    @Test
    void sinceIsWhenItWasTakenBackLast() throws Exception {
        allow();
        takeBack();
        allow();
        takeBack();

        String lastTime = read(history(), "$.content[0].withdrawnAt");
        state().andExpect(jsonPath("$[0].granted").value(false))
                .andExpect(jsonPath("$[0].since").value(lastTime));
    }

    @Test
    void doingItAgainChangesNothingAndPublishesNothing() throws Exception {
        takeBack().andExpect(status().isNoContent()); // there was nothing to take back
        assertThat(factsAbout(patient)).isEmpty();

        String allowed = read(allow(), "$.since");
        allow().andExpect(status().isOk()).andExpect(jsonPath("$.since").value(allowed));
        takeBack();
        String takenBack = read(state(), "$[0].since");
        takeBack().andExpect(status().isNoContent());

        state().andExpect(jsonPath("$[0].since").value(takenBack));
        history().andExpect(jsonPath("$.page.totalElements").value(1));
        assertThat(factsAbout(patient)).containsExactly("consent.granted", "consent.withdrawn");
    }

    @Test
    void aLoginWithoutAPatientDecidesForNobody() throws Exception {
        String unknown = UUID.randomUUID().toString();

        for (MockHttpServletRequestBuilder request : List.of(put(ASSISTANT), delete(ASSISTANT))) {
            mockMvc.perform(as(unknown, request, "PATIENT"))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.detail").value(containsString("isn't linked to a patient record")));
        }

        assertThat(everyConsent()).isZero();
    }

    @Test
    void aLoginThatIsUnlinkedLosesItAtOnce() throws Exception {
        allow().andExpect(status().isOk());
        links.delete(link);

        takeBack().andExpect(status().isForbidden());
        state().andExpect(status().isForbidden());
    }

    @Test
    void anIdInTheRequestIsNotLookedAt() throws Exception {
        UUID someoneElse = UUID.randomUUID();

        mockMvc.perform(as(login, put(ASSISTANT).param("patientId", someoneElse.toString()), "PATIENT"))
                .andExpect(status().isOk());

        assertThat(factsAbout(someoneElse)).isEmpty();
        assertThat(factsAbout(patient)).containsExactly("consent.granted");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRACTITIONER", "ADMIN"})
    void staffWhoAreAlsoPatientsDecideForThemselvesOnly(String role) throws Exception {
        mockMvc.perform(as(login, put(ASSISTANT), role, "PATIENT")).andExpect(status().isOk());
        mockMvc.perform(as(login, delete(ASSISTANT), role)).andExpect(status().isForbidden());

        assertThat(factsAbout(patient)).containsExactly("consent.granted");
        assertThat(everyConsent()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {CONSENTS, HISTORY})
    void aPatientSeesOnlyTheirOwn(String path) throws Exception {
        String someoneElse = UUID.randomUUID().toString();

        mockMvc.perform(as(login, get(path).param("patientId", someoneElse), "PATIENT"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mockMvc.perform(as(login, get(path).param("patientId", patient.toString()), "PATIENT"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRACTITIONER", "ADMIN"})
    void staffSeeWhatAnyPatientAllows(String role) throws Exception {
        allow();
        String staff = UUID.randomUUID().toString();

        mockMvc.perform(as(staff, get(CONSENTS).param("patientId", patient.toString()), role))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].granted").value(true));
        mockMvc.perform(as(staff, get(HISTORY).param("patientId", patient.toString()), role))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void theHistoryComesInPagesOfAtMost100() throws Exception {
        allow();
        takeBack();
        allow();

        historyWith("size", "1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].withdrawnAt").isEmpty())
                .andExpect(jsonPath("$.page.totalPages").value(2));
        historyWith("size", "101").andExpect(status().isBadRequest());
        historyWith("sort", "secret").andExpect(status().isBadRequest());
    }

    @Test
    void aRequestThatMakesNoSenseIsA400() throws Exception {
        String unknownScope = CONSENTS + "/EVERYTHING";

        mockMvc.perform(as(login, put(unknownScope), "PATIENT")).andExpect(status().isBadRequest());
        mockMvc.perform(as(login, delete(unknownScope), "PATIENT")).andExpect(status().isBadRequest());
        mockMvc.perform(as(login, get(CONSENTS), "PATIENT")).andExpect(status().isBadRequest());
        mockMvc.perform(as(login, get(HISTORY).param("patientId", "me"), "PATIENT"))
                .andExpect(status().isBadRequest());
    }

    private ResultActions allow() throws Exception {
        return mockMvc.perform(as(login, put(ASSISTANT), "PATIENT"));
    }

    private ResultActions takeBack() throws Exception {
        return mockMvc.perform(as(login, delete(ASSISTANT), "PATIENT"));
    }

    private ResultActions state() throws Exception {
        return mockMvc.perform(as(login, get(CONSENTS).param("patientId", patient.toString()), "PATIENT"));
    }

    private ResultActions history() throws Exception {
        return mockMvc.perform(as(login, get(HISTORY).param("patientId", patient.toString()), "PATIENT"));
    }

    private ResultActions historyWith(String name, String value) throws Exception {
        return mockMvc.perform(
                as(login, get(HISTORY).param("patientId", patient.toString()).param(name, value), "PATIENT"));
    }

    private static String read(ResultActions answer, String path) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), path);
    }

    private List<String> factsAbout(UUID patientId) {
        return jdbc.sql("""
                        SELECT event ->> 'type' FROM outbox_event
                        WHERE event -> 'data' ->> 'patientId' = :patient ORDER BY position""")
                .param("patient", patientId.toString())
                .query(String.class)
                .list();
    }

    private int everyConsent() {
        return jdbc.sql("SELECT count(*) FROM consent").query(Integer.class).single();
    }

    private static MockHttpServletRequestBuilder as(
            String subject, MockHttpServletRequestBuilder request, String... roles) {
        GrantedAuthority[] authorities = Stream.of(roles)
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toArray(GrantedAuthority[]::new);
        return request.with(jwt().jwt(token -> token.subject(subject)).authorities(authorities));
    }
}
