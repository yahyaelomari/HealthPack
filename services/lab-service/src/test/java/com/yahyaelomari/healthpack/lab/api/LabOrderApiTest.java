package com.yahyaelomari.healthpack.lab.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.encounter.VisitNotFoundException;
import com.yahyaelomari.healthpack.common.encounter.VisitsUnavailableException;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.common.terminology.TerminologyUnavailableException;
import com.yahyaelomari.healthpack.common.terminology.UnknownCodeException;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** From the request to the database. clinical-service, terminology-service and identity-service are stand-ins. */
@SpringBootTest
@AutoConfigureMockMvc
class LabOrderApiTest extends AbstractIntegrationTest {

    private static final String BLOOD_COUNT = "58410-2";
    private static final String LIPIDS = "24331-1";

    private final UUID visit = UUID.randomUUID();
    private final UUID patient = UUID.randomUUID();
    private final UUID practitioner = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LabOrderRepository orders;

    @MockitoBean
    private VisitLookup visits;

    @MockitoBean
    private CodeLookup codes;

    @MockitoBean
    private LinkedPatientLookup logins;

    @BeforeEach
    void anOpenVisit() {
        when(visits.requireOpen(visit))
                .thenReturn(EncounterSummary.newBuilder()
                        .setPatientId(patient.toString())
                        .setPractitionerId(practitioner.toString())
                        .build());
        when(codes.require(anySet(), eq(BLOOD_COUNT)))
                .thenReturn(new CodedConcept(BLOOD_COUNT, "CBC panel - Blood by Automated count", null));
        when(codes.require(anySet(), eq(LIPIDS)))
                .thenReturn(new CodedConcept(LIPIDS, "Lipid 1996 panel - Serum or Plasma", null));
        when(logins.patientOf(any())).thenReturn(Optional.of(patient));
    }

    @AfterEach
    void leaveNothingBehind() {
        orders.deleteAll();
    }

    @Test
    void anOrderBelongsToThePatientOfTheVisit() throws Exception {
        String id = idOf(place(BLOOD_COUNT)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/lab-orders/"))));

        mockMvc.perform(as("PATIENT", get("/api/v1/lab-orders/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.encounterId").value(visit.toString()))
                .andExpect(jsonPath("$.patientId").value(patient.toString()))
                .andExpect(jsonPath("$.practitionerId").value(practitioner.toString()))
                .andExpect(jsonPath("$.code").value(BLOOD_COUNT))
                .andExpect(jsonPath("$.display").value("CBC panel - Blood by Automated count"))
                .andExpect(jsonPath("$.priority").value("STAT"))
                .andExpect(jsonPath("$.status").value("ORDERED"));
    }

    @Test
    void theSameTestIsNotOrderedTwiceWhileTheFirstOneWaits() throws Exception {
        String first = idOf(place(BLOOD_COUNT));

        place(BLOOD_COUNT)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("already ordered")));
        place(LIPIDS).andExpect(status().isCreated());

        cancel(first, "wrong tube").andExpect(status().isOk());
        place(BLOOD_COUNT).andExpect(status().isCreated());
    }

    @Test
    void aCancelledOrderKeepsTheReasonAndStaysCancelled() throws Exception {
        String id = idOf(place(BLOOD_COUNT));

        cancel(id, "ordered for the wrong visit")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("ordered for the wrong visit"))
                .andExpect(jsonPath("$.version").value(1));
        cancel(id, "again").andExpect(status().isConflict());
    }

    @ParameterizedTest
    @MethodSource
    void nothingIsOrderedWhenTheVisitDoesNotAllowIt(RuntimeException problem, int expected) throws Exception {
        when(visits.requireOpen(visit)).thenThrow(problem);

        place(BLOOD_COUNT).andExpect(status().is(expected));

        assertThat(orders.count()).isZero();
    }

    static Stream<Arguments> nothingIsOrderedWhenTheVisitDoesNotAllowIt() {
        return Stream.of(
                Arguments.of(new VisitNotFoundException(UUID.randomUUID()), 404),
                Arguments.of(new StatusConflictException("closed"), 409),
                Arguments.of(new VisitsUnavailableException(new IllegalStateException("down")), 503));
    }

    @Test
    void aCodeThatNobodyKnowsIsRefused() throws Exception {
        when(codes.require(anySet(), eq("0-0")))
                .thenThrow(new UnknownCodeException(Set.of(ConceptCategory.PANEL), "0-0"));
        when(codes.require(anySet(), eq("1-8")))
                .thenThrow(new TerminologyUnavailableException(new IllegalStateException("down")));

        place("0-0").andExpect(status().isBadRequest());
        place("1-8").andExpect(status().isServiceUnavailable());

        assertThat(orders.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"encounterId\": \"11111111-1111-4111-8111-111111111111\", \"code\": \" \", \"priority\": \"STAT\"}",
                "{\"encounterId\": \"11111111-1111-4111-8111-111111111111\", \"code\": \"58410-2\"}",
                "{\"encounterId\": \"11111111-1111-4111-8111-111111111111\", \"code\": \"58410-2\", \"priority\": \"NOW\"}"
            })
    void anIncompleteOrderIsRefused(String body) throws Exception {
        mockMvc.perform(as("PRACTITIONER", post("/api/v1/lab-orders"))
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aPatientSeesOnlyTheirOwnOrders() throws Exception {
        String id = idOf(place(BLOOD_COUNT));
        when(logins.patientOf(any())).thenReturn(Optional.of(UUID.randomUUID()));

        mockMvc.perform(as("PATIENT", get("/api/v1/lab-orders/{id}", id))).andExpect(status().isNotFound());
        mockMvc.perform(as("PATIENT", list())).andExpect(status().isForbidden());
    }

    @Test
    void theListIsNewestFirstAndCanBeFilteredByStatus() throws Exception {
        cancel(idOf(place(BLOOD_COUNT)), "wrong tube");
        place(LIPIDS);

        mockMvc.perform(as("PRACTITIONER", list()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].code").value(contains(LIPIDS, BLOOD_COUNT)));
        mockMvc.perform(as("PATIENT", list().param("status", "ORDERED")))
                .andExpect(jsonPath("$.content[*].code").value(contains(LIPIDS)));
        mockMvc.perform(as("PATIENT", list().param("status", "RESULTED,CANCELLED")))
                .andExpect(jsonPath("$.content[*].code").value(contains(BLOOD_COUNT)));
    }

    @Test
    void anOrderThatDoesNotExistIsNotFound() throws Exception {
        String nobody = UUID.randomUUID().toString();

        mockMvc.perform(as("PRACTITIONER", get("/api/v1/lab-orders/{id}", nobody)))
                .andExpect(status().isNotFound());
        cancel(nobody, "typo").andExpect(status().isNotFound());
    }

    private ResultActions place(String code) throws Exception {
        return mockMvc.perform(as("PRACTITIONER", post("/api/v1/lab-orders"))
                .contentType("application/json")
                .content("""
                        {"encounterId": "%s", "code": "%s", "priority": "STAT"}""".formatted(visit, code)));
    }

    private ResultActions cancel(String id, String reason) throws Exception {
        return mockMvc.perform(as("PRACTITIONER", post("/api/v1/lab-orders/{id}/cancel", id))
                .contentType("application/json")
                .content("""
                        {"reason": "%s"}""".formatted(reason)));
    }

    private MockHttpServletRequestBuilder list() {
        return get("/api/v1/lab-orders").param("patientId", patient.toString());
    }

    private static String idOf(ResultActions placed) throws Exception {
        return JsonPath.read(placed.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
