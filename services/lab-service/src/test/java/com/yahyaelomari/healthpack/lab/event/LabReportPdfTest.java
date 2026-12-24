package com.yahyaelomari.healthpack.lab.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.Priority;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.service.LabReportService;
import com.yahyaelomari.healthpack.lab.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.lab.support.Messages;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What document-service gets for saved results, compared with the example that its own test reads. */
@SpringBootTest(properties = "healthpack.lab.zone=Europe/Paris")
class LabReportPdfTest extends AbstractIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.shared();

    private final UUID patient = UUID.randomUUID();
    private final UUID practitioner = UUID.randomUUID();
    private final String controlId = UUID.randomUUID().toString();

    @Autowired
    private LabReportService labReports;

    @Autowired
    private LabOrderRepository orders;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private CodeLookup codes;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void theseTestsExist() {
        when(codes.find(anySet(), anyCollection()))
                .thenReturn(Map.of(
                        "2823-3", new CodedConcept("2823-3", "Potassium", null),
                        "2345-7", new CodedConcept("2345-7", "Glucose", null)));
        when(clock.instant()).thenReturn(Instant.parse("2026-01-12T09:15:00Z"));
    }

    @AfterEach
    void leaveNothingBehind() {
        orders.deleteAll();
        jdbc.sql("DELETE FROM outbox_message").update();
    }

    @Test
    void savedResultsBecomeADocument() throws IOException {
        UUID order = order();

        send(Messages.results(controlId, patient, order).replace("|4.1|", "|4.10|"));

        JsonNode command = commandFor(order).getFirst();
        assertThat(command).isEqualTo(JSON.readTree("""
                {"idempotencyKey": "lab-report:%s", "type": "LAB_REPORT", "patientId": "%s",
                 "content": {
                    "practitionerId": "%s", "test": "Basic metabolic panel", "reportedAt": "2026-01-12T09:15:00Z",
                    "timeZone": "Europe/Paris",
                    "values": [
                        {"name": "Potassium", "value": "4.10", "unit": "mmol/L", "normal": "3.5 to 5.1",
                         "flag": "NORMAL", "measuredAt": "2026-01-12T08:50:00Z"},
                        {"name": "Glucose", "value": "104", "unit": "mg/dL", "normal": "up to 100",
                         "flag": "HIGH", "measuredAt": "2026-01-12T08:30:00Z"}]}}""".formatted(order, patient, practitioner)));
        JsonNode example = JSON.readTree(new ClassPathResource("messages/pdf-render-lab-report.json").getInputStream());
        assertThat(command.propertyNames()).isEqualTo(example.propertyNames());
        assertThat(command.at("/content").propertyNames())
                .isEqualTo(example.at("/content").propertyNames());
        assertThat(command.at("/content/values/0").propertyNames())
                .isEqualTo(example.at("/content/values/0").propertyNames());
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "3.5-5.1, 3.5 to 5.1, NORMAL",
                ">=60, from 60, LOW",
                "<5, up to 5, NORMAL",
                "see comment, null, null"
            },
            nullValues = "null")
    void theNormalRangeIsInWordsAndIsLeftOutWhenThereIsNone(String range, String words, String flag) {
        UUID order = order();

        send(Messages.results(controlId, patient, order).replace("|3.5-5.1|N|", "|" + range + "||"));

        JsonNode potassium = commandFor(order).getFirst().at("/content/values/0");
        assertThat(potassium.path("normal").asStringOpt()).isEqualTo(Optional.ofNullable(words));
        assertThat(potassium.path("flag").asStringOpt()).isEqualTo(Optional.ofNullable(flag));
    }

    @Test
    void theSameMessageAgainAsksForNoSecondDocument() {
        UUID order = order();
        String message = Messages.results(controlId, patient, order);

        send(message);
        send(message);

        assertThat(commandFor(order)).hasSize(1);
    }

    @Test
    void withoutSavedResultsThereIsNoDocument() {
        UUID order = order();

        String answer = labReports.receive("laboratory", Messages.results(controlId, UUID.randomUUID(), order));

        assertThat(answer).contains("MSA|AE|");
        assertThat(commandFor(order)).isEmpty();
    }

    private void send(String message) {
        assertThat(labReports.receive("laboratory", message)).contains("MSA|AA|");
    }

    private List<JsonNode> commandFor(UUID order) {
        String sent = "SELECT data FROM outbox_message WHERE queue = 'pdf.render' AND data ->> 'idempotencyKey' = :key";
        List<String> commands = jdbc.sql(sent)
                .param("key", "lab-report:" + order)
                .query(String.class)
                .list();
        return commands.stream().map(JSON::readTree).toList();
    }

    private UUID order() {
        return orders.saveAndFlush(LabOrder.builder()
                        .encounterId(UUID.randomUUID())
                        .patientId(patient)
                        .practitionerId(practitioner)
                        .code("24321-2")
                        .display("Basic metabolic panel")
                        .priority(Priority.ROUTINE)
                        .orderedAt(Instant.parse("2026-01-12T08:00:00Z"))
                        .build())
                .getId();
    }
}
