package com.yahyaelomari.healthpack.identity.event;

import static com.yahyaelomari.healthpack.identity.support.Broker.publishedAbout;
import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import com.yahyaelomari.healthpack.identity.service.ConsentService;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.identity.support.Broker;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** From a change in the service to the topic in a real Kafka, compared with the example that the readers' tests use. */
@SpringBootTest(properties = {"healthpack.scheduled-jobs.enabled=true", "healthpack.outbox.interval=100ms"})
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class ConsentFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    @Autowired
    private ConsentService consents;

    @Autowired
    private JdbcClient jdbc;

    @AfterEach
    void leaveNothingBehind() {
        SecurityContextHolder.clearContext();
        jdbc.sql("DELETE FROM consent").update();
    }

    @Test
    void readersSeeWhatAPatientAllowedAndTookBackInOrder() throws IOException {
        List<JsonNode> example = JsonMapper.shared()
                .readTree(new ClassPathResource("events/consents.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
        logIn(example.getFirst().get("actor").asString());
        JsonNode data = example.getFirst().get("data");
        UUID patient = UUID.fromString(data.get("patientId").asString());
        ConsentScope scope = ConsentScope.valueOf(data.get("scope").asString());

        consents.grant(patient, scope);
        consents.grant(patient, scope); // it already is: nothing happened, so nothing is said
        consents.withdraw(patient, scope);
        consents.grant(patient, scope);

        // The patient is the key, so all of it is in one partition: a reader sees the last yes after the withdrawal
        List<JsonNode> facts = publishedAbout(ConsentFacts.TOPIC, patient, 3);
        assertThat(facts)
                .map(fact -> fact.get("type").asString())
                .containsExactly("consent.granted", "consent.withdrawn", "consent.granted");
        assertThat(withoutWhatIsNewInEveryRun(facts.subList(0, 2))).isEqualTo(withoutWhatIsNewInEveryRun(example));

        List<String> saved = consents.historyOf(patient, PageRequest.of(0, 10, Sort.by("grantedAt")))
                .map(consent -> consent.id().toString())
                .getContent();
        assertThat(facts)
                .map(fact -> fact.get("data").get("consentId").asString())
                .containsExactly(saved.getFirst(), saved.getFirst(), saved.getLast());
    }

    private static List<JsonNode> withoutWhatIsNewInEveryRun(List<JsonNode> facts) {
        return facts.stream()
                .map(fact -> {
                    ObjectNode copy = (ObjectNode) fact.deepCopy();
                    copy.remove(List.of("id", "time", "correlationid"));
                    ((ObjectNode) copy.get("data")).remove("consentId");
                    return (JsonNode) copy;
                })
                .toList();
    }

    private static void logIn(String subject) {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(subject)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    }
}
