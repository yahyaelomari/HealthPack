package com.yahyaelomari.healthpack.lab.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.common.terminology.TerminologyUnavailableException;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import com.yahyaelomari.healthpack.lab.domain.Priority;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.repository.LabResultRepository;
import com.yahyaelomari.healthpack.lab.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.lab.support.Messages;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionOperations;

/** From a laboratory's message to the record that the patient reads. */
@SpringBootTest
@AutoConfigureMockMvc
class LabReportApiTest extends AbstractIntegrationTest {

    private static final Instant NINE = Instant.parse("2026-01-12T09:00:00Z");

    private final UUID patient = UUID.randomUUID();
    private final String controlId = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LabOrderRepository orders;

    @Autowired
    private LabResultRepository results;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionOperations transaction;

    @MockitoBean
    private CodeLookup codes;

    @MockitoBean
    private LinkedPatientLookup logins;

    @BeforeEach
    void theseTestsExist() {
        List<String> known = List.of("2823-3", "2345-7");
        when(codes.find(any(), anyCollection()))
                .thenAnswer(call -> call.<Collection<String>>getArgument(1).stream()
                        .filter(known::contains)
                        .collect(Collectors.toMap(
                                Function.identity(), code -> new CodedConcept(code, "Test " + code, null))));
        when(logins.patientOf(any())).thenReturn(Optional.of(patient));
    }

    @AfterEach
    void leaveNothingBehind() {
        orders.deleteAll();
    }

    @Test
    void thePatientCanReadTheResults() throws Exception {
        LabOrder order = order(Priority.ROUTINE, NINE);
        mockMvc.perform(as("PATIENT", get("/api/v1/lab-orders/{id}/results", order.getId())))
                .andExpect(jsonPath("$").isEmpty());

        assertThat(send(Messages.results(controlId, patient, order.getId()))).contains("MSA|AA|" + controlId);

        mockMvc.perform(as("PATIENT", get("/api/v1/lab-orders/{id}/results", order.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(contains("2345-7", "2823-3")))
                .andExpect(jsonPath("$[0].referenceLow").value(nullValue()))
                .andExpect(jsonPath("$[1].display").value("Test 2823-3"))
                .andExpect(jsonPath("$[1].value").value(4.1))
                .andExpect(jsonPath("$[1].unit").value("mmol/L"))
                .andExpect(jsonPath("$[1].referenceLow").value(3.5))
                .andExpect(jsonPath("$[1].referenceHigh").value(5.1))
                .andExpect(jsonPath("$[*].flag").value(contains("HIGH", "NORMAL")))
                .andExpect(jsonPath("$[1].measuredAt").value("2026-01-12T08:50:00Z"));
        assertThat(statusOf(order)).isEqualTo(OrderStatus.RESULTED);
    }

    @Test
    void aDangerousValueIsMarkedEvenWhenTheLaboratoryDoesNot() throws Exception {
        LabOrder order = order(Priority.STAT, NINE);
        String message = Messages.results(controlId, patient, order.getId());

        send(message.replace("|4.1|mmol/L|3.5-5.1|N|", "|6.9|mmol/L|3.5-5.1||")
                // The limit is in mg/dL, so it says nothing about this one
                .replace("|104|mg/dL|<100|H|", "|5.5|mmol/L|<5.6||"));

        mockMvc.perform(as("PATIENT", get("/api/v1/lab-orders/{id}/results", order.getId())))
                .andExpect(jsonPath("$[*].flag").value(contains("NORMAL", "CRITICAL_HIGH")));
        assertThat(criticalValuesOf(order)).isOne();
    }

    @Test
    void anAbnormalValueThatIsNoDangerCausesNoAlert() throws Exception {
        LabOrder order = order(Priority.STAT, NINE);

        send(Messages.results(controlId, patient, order.getId()));

        assertThat(criticalValuesOf(order)).isZero();
    }

    /** AlertTopologyTest shows what follows: one alert for each series within 15 minutes. */
    @Test
    void theSameValueIsARepeatOnlyForThePractitionerWhoHeardOfIt() {
        UUID practitioner = UUID.randomUUID();
        LabOrder first = order(Priority.STAT, NINE, practitioner);
        LabOrder again = order(Priority.STAT, NINE, practitioner);
        LabOrder ofAnother = order(Priority.STAT, NINE);

        List.of(first, again, ofAnother)
                .forEach(order -> send(Messages.results(order.getId().toString(), patient, order.getId())
                        .replace("|4.1|", "|6.9|")));

        assertThat(seriesOf(again)).isEqualTo(seriesOf(first)).isNotEqualTo(seriesOf(ofAnother));
    }

    @Test
    void theCourseOfOneValueIsNewestFirst() throws Exception {
        String first = Messages.results(
                controlId, patient, order(Priority.ROUTINE, NINE).getId());
        String second = Messages.results(
                controlId + "-2", patient, order(Priority.ROUTINE, NINE).getId());
        send(first);
        send(second.replace("|4.1|", "|4.4|").replace("20260112095000", "20260212095000"));

        mockMvc.perform(as("PATIENT", get("/api/v1/lab-results"))
                        .param("patientId", patient.toString())
                        .param("code", "2823-3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].value").value(contains(4.4, 4.1)));
        mockMvc.perform(as("PRACTITIONER", get("/api/v1/lab-results")).param("patientId", patient.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(4));
        mockMvc.perform(as("PRACTITIONER", get("/api/v1/lab-results"))
                        .param("patientId", UUID.randomUUID().toString()))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(as("PATIENT", get("/api/v1/lab-results?sort=nonsense")).param("patientId", patient.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void someoneElsesResultsLookLikeAnOrderThatDoesNotExist() throws Exception {
        LabOrder order = order(Priority.ROUTINE, NINE);
        send(Messages.results(controlId, patient, order.getId()));
        when(logins.patientOf(any())).thenReturn(Optional.of(UUID.randomUUID()));

        mockMvc.perform(as("PATIENT", get("/api/v1/lab-orders/{id}/results", order.getId())))
                .andExpect(status().isNotFound());
        mockMvc.perform(as("PATIENT", get("/api/v1/lab-results")).param("patientId", patient.toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void theSameMessageTwiceIsAcceptedTwiceAndSavedOnce() throws Exception {
        LabOrder order = order(Priority.ROUTINE, NINE);
        String message = Messages.results(controlId, patient, order.getId());

        List<CompletableFuture<String>> answers = List.of(
                CompletableFuture.supplyAsync(() -> send(message)), CompletableFuture.supplyAsync(() -> send(message)));

        assertThat(answers).allSatisfy(answer -> assertThat(answer.join()).contains("MSA|AA|"));
        assertThat(send(message)).contains("MSA|AA|");
        assertThat(results.findByLabOrderIdOrderByCode(order.getId())).hasSize(2);
    }

    /** One copy of the service has saved the message, but not committed yet, when the same one reaches another copy. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aCopyOfTheServiceWaitsForTheOneThatSavesTheSameMessage(boolean firstCopyCrashes) {
        LabOrder order = order(Priority.ROUTINE, NINE);
        String message = Messages.results(controlId, patient, order.getId());

        CompletableFuture<String> second = transaction.execute(status -> {
            assertThat(send(message)).contains("MSA|AA|");
            CompletableFuture<String> waiting = CompletableFuture.supplyAsync(() -> send(message));
            await().until(this::somebodyWaitsForALock);
            if (firstCopyCrashes) {
                status.setRollbackOnly();
            }
            return waiting;
        });

        assertThat(second.join()).contains("MSA|AA|");
        assertThat(results.findByLabOrderIdOrderByCode(order.getId())).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource({"|LIS|, |LIS2|", "|LIS|, |LIS^1.2.3^ISO|", "|CITYLAB|, |VILLAGELAB|", "|LIS|CITYLAB|, |||"})
    void twoComputersBehindOneLoginCanUseTheSameNumber(String one, String other) {
        LabOrder first = order(Priority.ROUTINE, NINE);
        LabOrder second = order(Priority.ROUTINE, NINE);

        assertThat(send(Messages.results(controlId, patient, first.getId()))).contains("MSA|AA|");
        assertThat(send(Messages.results(controlId, patient, second.getId()).replace(one, other)))
                .contains("MSA|AA|");

        assertThat(results.findByLabOrderIdOrderByCode(second.getId())).hasSize(2);
    }

    @Test
    void aNumberThatWasUsedForAnotherMessageIsRefused() {
        LabOrder answered = order(Priority.ROUTINE, NINE);
        LabOrder waiting = order(Priority.ROUTINE, NINE);
        String first = Messages.results(controlId, patient, answered.getId());
        send(first);
        String second = Messages.results(controlId, patient, waiting.getId());
        String ofBoth = second + first.substring(first.indexOf("OBR|"));

        String otherValue = first.replace("|4.1|", "|6.9|");
        String otherUnit = first.replace("|mmol/L|", "|mg/dL|");
        String oneValueLess = first.substring(0, first.indexOf("OBX|2"));

        assertThat(List.of(second, ofBoth, otherValue, otherUnit, oneValueLess))
                .allSatisfy(message -> assertThat(send(message))
                        .contains("MSA|AE|", "control ID was used before for another message"));
        assertThat(statusOf(waiting)).isEqualTo(OrderStatus.ORDERED);
        assertThat(results.findByLabOrderIdOrderByCode(waiting.getId())).isEmpty();
        assertThat(send(first)).contains("MSA|AA|");

        assertThat(send(second.replace(controlId, controlId + "-2"))).contains("MSA|AA|");
        assertThat(results.findByLabOrderIdOrderByCode(waiting.getId())).hasSize(2);
    }

    @Test
    void anAnsweredOrderTakesNoOtherResults() {
        LabOrder order = order(Priority.ROUTINE, NINE);
        send(Messages.results(controlId, patient, order.getId()));

        assertThat(send(Messages.results(controlId + "-2", patient, order.getId())))
                .contains("MSA|AE|", "takes no more results");
        assertThat(results.findByLabOrderIdOrderByCode(order.getId())).hasSize(2);
    }

    @Test
    void resultsForAnotherPatientAreRefused() {
        LabOrder order = order(Priority.ROUTINE, NINE);

        assertThat(send(Messages.results(controlId, UUID.randomUUID(), order.getId())))
                .contains("MSA|AE|", "is for another patient");
        assertThat(statusOf(order)).isEqualTo(OrderStatus.ORDERED);
    }

    @Test
    void oneBadOrderKeepsTheWholeMessageOutAndItCanBeSentAgain() {
        LabOrder order = order(Priority.ROUTINE, NINE);
        String good = Messages.results(controlId, patient, order.getId());
        String second = """
                OBR|2|%s|A-4712|2345-7^Glucose^LN|||20260112093000+0100|||||||||||||||20260112101500+0100|||F
                OBX|1|NM|2345-7^Glucose^LN||90|mg/dL|<100|N|||F
                """.formatted(UUID.randomUUID());

        assertThat(send(good + second)).contains("MSA|AE|", "doesn't exist");
        assertThat(results.findByLabOrderIdOrderByCode(order.getId())).isEmpty();

        assertThat(send(good)).contains("MSA|AA|");
    }

    @Test
    void aTestThatNobodyKnowsIsRefusedByName() {
        LabOrder order = order(Priority.ROUTINE, NINE);

        assertThat(send(Messages.results(controlId, patient, order.getId()).replace("2345-7", "0-0")))
                .contains("MSA|AE|", "Unknown tests: 0-0");
        assertThat(statusOf(order)).isEqualTo(OrderStatus.ORDERED);
    }

    @Test
    void whenTheCodesCannotBeCheckedTheLaboratoryHasToTryAgain() throws Exception {
        LabOrder order = order(Priority.ROUTINE, NINE);
        when(codes.find(any(), anyCollection()))
                .thenThrow(new TerminologyUnavailableException(new IllegalStateException("down")));

        mockMvc.perform(message(Messages.results(controlId, patient, order.getId())))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void somethingElseThanAMessageIsA400() throws Exception {
        mockMvc.perform(message("hello")).andExpect(status().isBadRequest());
        mockMvc.perform(message("x".repeat(200_001))).andExpect(status().isBadRequest());
        mockMvc.perform(message("hello").contentType("application/json")).andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void theMostUrgentWorkComesFirst() throws Exception {
        LabOrder routine = order(Priority.ROUTINE, NINE);
        LabOrder stat = order(Priority.STAT, NINE.plusSeconds(600));
        LabOrder laterStat = order(Priority.STAT, NINE.plusSeconds(900));
        LabOrder urgent = order(Priority.URGENT, NINE.plusSeconds(300));
        LabOrder cancelled = order(Priority.STAT, NINE);
        cancelled.cancel("wrong tube");
        orders.saveAndFlush(cancelled);

        mockMvc.perform(as("LAB", get("/api/v1/lab-orders/waiting")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id")
                        .value(contains(
                                stat.getId().toString(),
                                laterStat.getId().toString(),
                                urgent.getId().toString(),
                                routine.getId().toString())))
                .andExpect(jsonPath("$.content[0].patientId").value(patient.toString()))
                .andExpect(jsonPath("$.content[0].encounterId").doesNotExist());
        mockMvc.perform(as("LAB", get("/api/v1/lab-orders/waiting?page=1&size=1&sort=nonsense")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id")
                        .value(contains(laterStat.getId().toString())));
        mockMvc.perform(as("LAB", get("/api/v1/lab-orders/waiting?size=101"))).andExpect(status().isBadRequest());
        // So far back that the number of orders to skip has no room in an int
        mockMvc.perform(as("LAB", get("/api/v1/lab-orders/waiting?page=99999999")))
                .andExpect(status().isBadRequest());
    }

    private LabOrder order(Priority priority, Instant orderedAt) {
        return order(priority, orderedAt, UUID.randomUUID());
    }

    private LabOrder order(Priority priority, Instant orderedAt, UUID practitioner) {
        return orders.saveAndFlush(LabOrder.builder()
                .encounterId(UUID.randomUUID())
                .patientId(patient)
                .practitionerId(practitioner)
                .code("24321-2")
                .display("Basic metabolic 2000 panel - Serum or Plasma")
                .priority(priority)
                .orderedAt(orderedAt)
                .build());
    }

    /** What waits to be judged by the stream, which doesn't run here. */
    private int criticalValuesOf(LabOrder order) {
        return jdbc.sql("""
                        SELECT count(*) FROM outbox_event
                        WHERE topic = 'lab-service.critical-values' AND event -> 'data' ->> 'labOrderId' = :order""")
                .param("order", order.getId().toString())
                .query(Integer.class)
                .single();
    }

    private String seriesOf(LabOrder order) {
        return jdbc.sql("""
                        SELECT subject FROM outbox_event
                        WHERE topic = 'lab-service.critical-values' AND event -> 'data' ->> 'labOrderId' = :order""")
                .param("order", order.getId().toString())
                .query(String.class)
                .single();
    }

    private boolean somebodyWaitsForALock() {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM pg_locks WHERE NOT granted)")
                .query(Boolean.class)
                .single();
    }

    private OrderStatus statusOf(LabOrder order) {
        return orders.findById(order.getId()).orElseThrow().getStatus();
    }

    private String send(String text) {
        try {
            return mockMvc.perform(message(text))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static MockHttpServletRequestBuilder message(String text) {
        return as("LAB", post("/api/v1/lab-results/hl7"))
                .contentType("application/hl7-v2")
                .content(text);
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
