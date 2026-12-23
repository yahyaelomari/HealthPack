package com.yahyaelomari.healthpack.lab.api;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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
                .andExpect(jsonPath("$[1].measuredAt").value("2026-01-12T08:50:00Z"));
        assertThat(statusOf(order)).isEqualTo(OrderStatus.RESULTED);
    }

    @Test
    void someoneElsesResultsLookLikeAnOrderThatDoesNotExist() throws Exception {
        LabOrder order = order(Priority.ROUTINE, NINE);
        send(Messages.results(controlId, patient, order.getId()));
        when(logins.patientOf(any())).thenReturn(Optional.of(UUID.randomUUID()));

        mockMvc.perform(as("PATIENT", get("/api/v1/lab-orders/{id}/results", order.getId())))
                .andExpect(status().isNotFound());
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
    }

    private LabOrder order(Priority priority, Instant orderedAt) {
        return orders.saveAndFlush(LabOrder.builder()
                .encounterId(UUID.randomUUID())
                .patientId(patient)
                .practitionerId(UUID.randomUUID())
                .code("24321-2")
                .display("Basic metabolic 2000 panel - Serum or Plasma")
                .priority(priority)
                .orderedAt(orderedAt)
                .build());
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
