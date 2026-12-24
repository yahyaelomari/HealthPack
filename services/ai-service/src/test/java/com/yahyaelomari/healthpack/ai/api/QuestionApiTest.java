package com.yahyaelomari.healthpack.ai.api;

import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.ai.domain.Question;
import com.yahyaelomari.healthpack.ai.repository.QuestionLog;
import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.ai.support.OtherServices;
import com.yahyaelomari.healthpack.ai.support.Stored;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class QuestionApiTest extends AbstractIntegrationTest {

    private static final Instant NINE = Instant.parse("2026-03-02T09:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private QuestionLog log;

    private final UUID patient = OtherServices.patient();
    private final String login = OtherServices.loginOf(patient);

    @Test
    void aPatientSeesTheirQuestionsWithTheSourcesNewestFirst() throws Exception {
        Stored stored = new Stored(jdbc);
        UUID first = stored.question(patient, "How was my potassium?", NINE);
        UUID second = stored.question(patient, "And my knee?", NINE.plusSeconds(60));
        stored.question(OtherServices.patient(), "Somebody else's", NINE);
        // One that is being answered right now
        log.begin(new Question(UUID.randomUUID(), patient, "Not yet", List.of()), NINE.plusSeconds(120));

        ask(login, patient, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains(second.toString(), first.toString())))
                .andExpect(jsonPath("$.content[1].question").value("How was my potassium?"))
                .andExpect(jsonPath("$.content[1].answer").value("Invented answer."))
                .andExpect(jsonPath("$.content[1].askedAt").value("2026-03-02T09:00:00Z"))
                .andExpect(
                        jsonPath("$.content[1].citations[0].documentId").value("22222222-2222-4222-8222-222222222222"))
                .andExpect(jsonPath("$.content[1].citations[0].page").value(2))
                .andExpect(jsonPath("$.content[1].citations[0].quote").value("invented"))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        ask(login, patient, "&size=1&page=1").andExpect(jsonPath("$.content[*].id", contains(first.toString())));
    }

    @Test
    void nobodySeesTheQuestionsOfSomebodyElse() throws Exception {
        String another = OtherServices.loginOf(OtherServices.patient());
        String notLinked = UUID.randomUUID().toString();

        ask(another, patient, "").andExpect(status().isForbidden());
        ask(notLinked, patient, "").andExpect(status().isForbidden());
    }

    /** Many practitioners are patients too. As one of them they may open every record, but not this. */
    @Test
    void aPractitionerWhoIsAlsoAPatientSeesOnlyTheirOwn() throws Exception {
        mockMvc.perform(get("/api/v1/ai/questions?patientId=" + OtherServices.patient())
                        .with(jwt().jwt(token -> token.subject(login))
                                .authorities(
                                        new SimpleGrantedAuthority("ROLE_PATIENT"),
                                        new SimpleGrantedAuthority("ROLE_PRACTITIONER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void withoutIdentityServiceNobodyIsLetIn() throws Exception {
        OtherServices.stop("identity");

        ask(login, patient, "").andExpect(status().isServiceUnavailable());
    }

    @ParameterizedTest
    @ValueSource(strings = {"&size=101", "&size=0", "&page=-1", "&sort=nothing", "&sort=question;drop"})
    void aPageThatMakesNoSenseIsA400(String paging) throws Exception {
        ask(login, patient, paging)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?patientId=not-an-id"})
    void thePatientIsNeeded(String query) throws Exception {
        mockMvc.perform(get("/api/v1/ai/questions" + query)
                        .with(jwt().jwt(token -> token.subject(login))
                                .authorities(new SimpleGrantedAuthority("ROLE_PATIENT"))))
                .andExpect(status().isBadRequest());
    }

    private ResultActions ask(String caller, UUID about, String paging) throws Exception {
        return mockMvc.perform(get("/api/v1/ai/questions?patientId=" + about + paging)
                .with(jwt().jwt(token -> token.subject(caller))
                        .authorities(new SimpleGrantedAuthority("ROLE_PATIENT"))));
    }
}
