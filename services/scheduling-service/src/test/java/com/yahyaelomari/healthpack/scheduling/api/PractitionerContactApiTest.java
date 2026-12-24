package com.yahyaelomari.healthpack.scheduling.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** An administrator sets where a practitioner can be reached. Who else is kept out is AccessRulesTest's subject. */
@SpringBootTest
@AutoConfigureMockMvc
class PractitionerContactApiTest extends AbstractIntegrationTest {

    private static final String ADDRESS = """
            {"email": "jamie.doe@clinic.example", "phone": "+33 6 12 34 56 78"}""";

    private final JsonMapper json = JsonMapper.shared();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PractitionerRepository practitioners;

    @Autowired
    private JdbcClient jdbc;

    private String id;

    @BeforeEach
    void aPractitionerIsRegistered() throws Exception {
        String npi = UUID.randomUUID().toString().substring(0, 10);
        String created = mockMvc.perform(asAdmin(post("/api/v1/practitioners")).content("""
                        {"npi": "%s", "fullName": "Dr. Jamie Doe", "specialty": "CARDIOLOGY"}""".formatted(npi)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        id = JsonPath.read(created, "$.id");
    }

    @AfterEach
    void leaveNothingBehind() {
        practitioners.deleteAll();
        jdbc.sql("DELETE FROM outbox_event").update();
    }

    @Test
    void theAddressIsKeptAndThePublicEntryDoesNotShowIt() throws Exception {
        mockMvc.perform(asAdmin(get("/api/v1/practitioners/{id}/contact", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(nullValue()));

        mockMvc.perform(asAdmin(put("/api/v1/practitioners/{id}/contact", id)).content(ADDRESS))
                .andExpect(status().isOk())
                .andExpect(content().json(ADDRESS));

        mockMvc.perform(asAdmin(get("/api/v1/practitioners/{id}/contact", id)))
                .andExpect(content().json(ADDRESS));
        mockMvc.perform(asAdmin(get("/api/v1/practitioners/{id}", id)))
                .andExpect(content().string(not(containsString("clinic.example"))));
    }

    @Test
    void theAuditLogLearnsThatTheAddressChangedButNotTheAddress() throws Exception {
        mockMvc.perform(asAdmin(put("/api/v1/practitioners/{id}/contact", id)).content(ADDRESS));
        // The same again is no change
        mockMvc.perform(asAdmin(put("/api/v1/practitioners/{id}/contact", id)).content(ADDRESS));

        List<JsonNode> facts = jdbc
                .sql("SELECT event FROM outbox_event WHERE topic = 'healthpack.practitioners' ORDER BY position")
                .query(String.class)
                .list()
                .stream()
                .map(json::readTree)
                .toList();
        assertThat(facts).extracting(fact -> fact.get("subject").asString()).containsOnly(id);
        assertThat(withoutWhatIsNewInEveryRun(facts)).isEqualTo(withoutWhatIsNewInEveryRun(examples()));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"email\": \"not an address\"}",
                "{\"email\": \"jamie.doe@clinic.example\", \"phone\": \"06 12 34 56 78\"}",
                "{\"email\": \"jamie.doe@clinic.example\", \"phone\": \"\"}",
            })
    void anAddressThatNothingWouldReachIsA400(String contact) throws Exception {
        mockMvc.perform(asAdmin(put("/api/v1/practitioners/{id}/contact", id)).content(contact))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anUnknownPractitionerIsA404() throws Exception {
        UUID unknown = UUID.randomUUID();

        mockMvc.perform(asAdmin(get("/api/v1/practitioners/{id}/contact", unknown)))
                .andExpect(status().isNotFound());
        mockMvc.perform(asAdmin(put("/api/v1/practitioners/{id}/contact", unknown))
                        .content(ADDRESS))
                .andExpect(status().isNotFound());
    }

    private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.contentType("application/json")
                .with(jwt().jwt(token -> token.subject("99999999-0000-4000-8000-000000000003"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }

    private List<JsonNode> examples() throws IOException {
        return json.readTree(
                        new ClassPathResource("events/practitioners.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
    }

    private static List<JsonNode> withoutWhatIsNewInEveryRun(List<JsonNode> facts) {
        return facts.stream()
                .map(fact -> (JsonNode)
                        ((ObjectNode) fact.deepCopy()).without(List.of("id", "time", "correlationid", "subject")))
                .toList();
    }
}
