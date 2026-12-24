package com.yahyaelomari.healthpack.pharmacy.event;

import static com.yahyaelomari.healthpack.pharmacy.support.Broker.publishedAbout;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NITROGLYCERIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.WARFARIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.pharmacy.api.dto.DispenseRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuePrescriptionRequest;
import com.yahyaelomari.healthpack.pharmacy.grpc.InteractionClient;
import com.yahyaelomari.healthpack.pharmacy.repository.DispenseRepository;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.pharmacy.service.DispenseService;
import com.yahyaelomari.healthpack.pharmacy.service.PrescriptionService;
import com.yahyaelomari.healthpack.pharmacy.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.pharmacy.support.Broker;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** From a change in the service to the topic in a real Kafka, compared with the example that the readers' tests use. */
@SpringBootTest(properties = {"healthpack.scheduled-jobs.enabled=true", "healthpack.outbox.interval=100ms"})
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class PrescriptionFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    private final JsonMapper json = JsonMapper.shared();

    @Autowired
    private PrescriptionService service;

    @Autowired
    private DispenseService dispensing;

    @Autowired
    private PrescriptionRepository prescriptions;

    @Autowired
    private DispenseRepository dispenses;

    @MockitoBean
    private VisitLookup visits;

    @MockitoBean
    private CodeLookup codes;

    @MockitoBean
    private InteractionClient interactions;

    @AfterEach
    void leaveNothingBehind() {
        SecurityContextHolder.clearContext();
        dispenses.deleteAll();
        prescriptions.deleteAll();
    }

    @Test
    void readersSeeEverythingThatHappenedToAPrescriptionInOrder() throws IOException {
        List<JsonNode> example = json.readTree(
                        new ClassPathResource("events/prescriptions.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .toList();
        JsonNode ids = example.getFirst().get("data");
        when(visits.requireOpen(any()))
                .thenReturn(EncounterSummary.newBuilder()
                        .setPatientId(ids.get("patientId").asString())
                        .setPractitionerId(ids.get("practitionerId").asString())
                        .build());

        logInAsIn(example.get(0));
        UUID handedOut = issue(ids, WARFARIN);
        logInAsIn(example.get(1));
        UUID key = UUID.randomUUID();
        dispensing.dispense(handedOut, key, new DispenseRequest(0L, 17));
        dispensing.dispense(
                handedOut, key, new DispenseRequest(0L, 17)); // the same click again is nothing that happened
        logInAsIn(example.get(2));
        UUID cancelled = issue(ids, NITROGLYCERIN);
        logInAsIn(example.get(3));
        service.cancel(cancelled, "a private reason");

        List<JsonNode> aboutHandedOut = publishedAbout(PrescriptionFacts.TOPIC, handedOut, 2);
        List<JsonNode> aboutCancelled = publishedAbout(PrescriptionFacts.TOPIC, cancelled, 2);
        assertThat(withoutWhatIsNewInEveryRun(aboutHandedOut))
                .isEqualTo(withoutWhatIsNewInEveryRun(example.subList(0, 2)));
        assertThat(withoutWhatIsNewInEveryRun(aboutCancelled))
                .isEqualTo(withoutWhatIsNewInEveryRun(example.subList(2, 4)));
        assertThat(aboutHandedOut + " " + aboutCancelled)
                .doesNotContain("855332", "warfarin", "198039", "nitroglycerin", "a day", "private reason", "quantity");
    }

    private UUID issue(JsonNode ids, CodedConcept drug) {
        when(codes.require(ConceptCategory.DRUG, drug.code())).thenReturn(drug);
        UUID visit = UUID.fromString(ids.get("encounterId").asString());
        return service.issue(new IssuePrescriptionRequest(visit, drug.code(), "1 a day", 30, 30, 2, null, null))
                .id();
    }

    private static List<JsonNode> withoutWhatIsNewInEveryRun(List<JsonNode> facts) {
        return facts.stream()
                .map(fact -> (JsonNode)
                        ((ObjectNode) fact.deepCopy()).without(List.of("id", "time", "correlationid", "subject")))
                .toList();
    }

    private static void logInAsIn(JsonNode fact) {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(fact.get("actor").asString())
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    }
}
