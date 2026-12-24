package com.yahyaelomari.healthpack.billing.event;

import static com.yahyaelomari.healthpack.billing.support.Broker.publishedAbout;
import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.repository.PriceRepository;
import com.yahyaelomari.healthpack.billing.service.InvoiceService;
import com.yahyaelomari.healthpack.billing.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.billing.support.Broker;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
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
class InvoiceFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    @Autowired
    private InvoiceService service;

    @Autowired
    private InvoiceRepository invoices;

    @Autowired
    private PriceRepository prices;

    @Autowired
    private JdbcClient jdbc;

    @AfterEach
    void leaveNothingBehind() {
        SecurityContextHolder.clearContext();
        invoices.deleteAll();
        jdbc.sql("DELETE FROM invoice_counter").update();
    }

    @Test
    void readersSeeThatAnInvoiceWasIssuedAndMadeVoidButNoAmount() throws IOException {
        List<JsonNode> example = JsonMapper.shared()
                .readTree(new ClassPathResource("events/invoices.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .filter(fact -> Set.of("invoice.issued", "invoice.voided")
                        .contains(fact.get("type").asString()))
                .toList();
        JsonNode ids = example.getFirst().get("data");
        logIn(example.getFirst().get("actor").asString());
        Invoice draft = Invoice.builder()
                .encounterId(UUID.fromString(ids.get("encounterId").asString()))
                .patientId(UUID.fromString(ids.get("patientId").asString()))
                .currency("EUR")
                .build();
        draft.addLine(prices.findById("VISIT-AMB").orElseThrow(), 1);
        UUID id = invoices.saveAndFlush(draft).getId();

        String number = service.issue(id).number();
        service.markVoid(id, "a private reason");

        List<JsonNode> published = publishedAbout(InvoiceFacts.TOPIC, id, 2);
        assertThat(published).hasSize(2);
        assertThat(withoutWhatIsNewInEveryRun(published)).isEqualTo(withoutWhatIsNewInEveryRun(example));
        assertThat(published.toString()).doesNotContain(number, "cents", "VISIT-AMB", "private reason");
    }

    private static List<JsonNode> withoutWhatIsNewInEveryRun(List<JsonNode> facts) {
        return facts.stream()
                .map(fact -> (JsonNode)
                        ((ObjectNode) fact.deepCopy()).without(List.of("id", "time", "correlationid", "subject")))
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
