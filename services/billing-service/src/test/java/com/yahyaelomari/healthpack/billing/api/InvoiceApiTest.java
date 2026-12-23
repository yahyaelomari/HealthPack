package com.yahyaelomari.healthpack.billing.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.repository.PriceRepository;
import com.yahyaelomari.healthpack.billing.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.common.security.IdentityUnavailableException;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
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
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** From the request to the database. identity-service is a stand-in, and the clock stands still. */
@SpringBootTest(properties = "healthpack.billing.zone=Europe/Berlin")
@AutoConfigureMockMvc
class InvoiceApiTest extends AbstractIntegrationTest {

    /** At the clinic the new year has begun half an hour ago. */
    private static final Instant NEW_YEARS_NIGHT = Instant.parse("2026-12-31T23:30:00Z");

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private InvoiceRepository invoices;

    @Autowired
    private PriceRepository prices;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private LinkedPatientLookup logins;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void thePatientIsLoggedIn() {
        when(logins.patientOf(any())).thenReturn(Optional.of(patient));
        when(clock.instant()).thenReturn(NEW_YEARS_NIGHT);
    }

    @AfterEach
    void leaveNothingBehind() {
        invoices.deleteAll();
        jdbc.sql("DELETE FROM invoice_counter").update();
    }

    @Test
    void anAdministratorCompletesADraftAndThePatientGetsIt() throws Exception {
        String id = draft(patient);

        addLine(id, "LAB-DRAW", 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.number").doesNotExist())
                .andExpect(jsonPath("$.total.cents").value(6500 + 2 * 1200));
        issue(id).andExpect(status().isOk());

        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.number").value("2027-000001"))
                .andExpect(jsonPath("$.issuedOn").value("2027-01-01"))
                .andExpect(jsonPath("$.dueOn").value("2027-01-31"))
                .andExpect(jsonPath("$.patientId").value(patient.toString()))
                .andExpect(jsonPath("$.lines[*].code").value(contains("VISIT-AMB", "LAB-DRAW")))
                .andExpect(jsonPath("$.lines[1].description").value("Taking a blood sample"))
                .andExpect(jsonPath("$.lines[1].quantity").value(2))
                .andExpect(jsonPath("$.lines[1].unitPrice.cents").value(1200))
                .andExpect(jsonPath("$.lines[1].total.cents").value(2400))
                .andExpect(jsonPath("$.total.cents").value(8900))
                .andExpect(jsonPath("$.total.currency").value("EUR"));
    }

    @Test
    void aLineCanBeTakenOffADraft() throws Exception {
        String id = draft(patient);
        String line = JsonPath.read(bodyOf(addLine(id, "ECG", 1)), "$.lines[1].id");

        removeLine(id, line)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[*].code").value(contains("VISIT-AMB")))
                .andExpect(jsonPath("$.total.cents").value(6500));
        removeLine(id, line).andExpect(status().isNotFound());
    }

    @Test
    void aNewPriceListChangesNoInvoice() throws Exception {
        String id = draft(patient);
        try {
            changePrice("VISIT-AMB", 9900);

            open(id).andExpect(jsonPath("$.total.cents").value(6500));
            addLine(id, "VISIT-AMB", 1).andExpect(jsonPath("$.total.cents").value(6500 + 9900));
        } finally {
            changePrice("VISIT-AMB", 6500);
        }
    }

    @Test
    void onlyADraftCanBeChanged() throws Exception {
        String id = draft(patient);
        String line = JsonPath.read(bodyOf(open(id)), "$.lines[0].id");
        issue(id).andExpect(status().isOk());

        addLine(id, "ECG", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("only a draft can be changed")));
        removeLine(id, line).andExpect(status().isConflict());
        issue(id).andExpect(status().isConflict());

        open(id).andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.number").value("2027-000001"));
    }

    @Test
    void anInvoiceWithoutLinesIsNotIssuedAndTakesNoNumber() throws Exception {
        String empty = draft(patient);
        removeLine(empty, JsonPath.read(bodyOf(open(empty)), "$.lines[0].id"));

        issue(empty)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("has no lines")));

        issue(draft(patient)).andExpect(jsonPath("$.number").value("2027-000001"));
    }

    @Test
    void aVoidInvoiceKeepsItsNumberAndThePatientStillFindsIt() throws Exception {
        String id = draft(patient);
        issue(id);

        makeVoid(id, "the visit was free of charge")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VOID"));

        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value("2027-000001"))
                .andExpect(jsonPath("$.voidReason").value("the visit was free of charge"));
        makeVoid(id, "again").andExpect(status().isConflict());
        issue(draft(patient)).andExpect(jsonPath("$.number").value("2027-000002"));
    }

    @Test
    void aPaidInvoiceCannotBeMadeVoid() throws Exception {
        String id = draft(patient);
        issue(id);
        jdbc.sql("UPDATE invoice SET status = 'PAID' WHERE id = :id")
                .param("id", UUID.fromString(id))
                .update();

        makeVoid(id, "too late")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("is PAID")));
    }

    @Test
    void aPatientNeverSeesADraftNotEvenAVoidOne() throws Exception {
        String waiting = draft(patient);
        String dropped = draft(patient);
        makeVoid(dropped, "nothing to charge").andExpect(status().isOk());

        for (String id : new String[] {waiting, dropped}) {
            mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}", id))).andExpect(status().isNotFound());
        }
        mockMvc.perform(as("PATIENT", listOf(patient)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(as("PATIENT", listOf(patient).param("status", "DRAFT")))
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void aPatientSeesOnlyTheirOwnInvoices() throws Exception {
        UUID someoneElse = UUID.randomUUID();
        String id = draft(someoneElse);
        issue(id);

        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}", id))).andExpect(status().isNotFound());
        mockMvc.perform(as("PATIENT", listOf(someoneElse))).andExpect(status().isForbidden());
        mockMvc.perform(as("PATIENT", get("/api/v1/invoices"))).andExpect(status().isForbidden());

        when(logins.patientOf(any())).thenReturn(Optional.empty());
        mockMvc.perform(as("PATIENT", listOf(patient))).andExpect(status().isForbidden());
    }

    @Test
    void whoAlsoWorksHereSeesOnlyTheirOwnInvoicesToo() throws Exception {
        UUID someoneElse = UUID.randomUUID();
        String theirs = draft(someoneElse);
        String own = draft(patient);
        issue(theirs);
        issue(own);

        mockMvc.perform(as("PRACTITIONER,PATIENT", get("/api/v1/invoices/{id}", own)))
                .andExpect(status().isOk());
        mockMvc.perform(as("PRACTITIONER,PATIENT", get("/api/v1/invoices/{id}", theirs)))
                .andExpect(status().isNotFound());
        mockMvc.perform(as("PRACTITIONER,PATIENT", listOf(someoneElse))).andExpect(status().isForbidden());
    }

    @Test
    void withoutIdentityServiceNobodyKnowsWhoseInvoicesTheyAre() throws Exception {
        String id = draft(patient);
        issue(id);
        when(logins.patientOf(any())).thenThrow(new IdentityUnavailableException(null));

        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}", id))).andExpect(status().isServiceUnavailable());
        mockMvc.perform(as("PATIENT", listOf(patient))).andExpect(status().isServiceUnavailable());
        open(id).andExpect(status().isOk());
    }

    @Test
    void theListIsNewestFirstAndCanBeFiltered() throws Exception {
        String first = draft(patient);
        String second = draft(patient);
        String other = draft(UUID.randomUUID());
        issue(first);

        mockMvc.perform(as("ADMIN", get("/api/v1/invoices")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains(other, second, first)))
                .andExpect(jsonPath("$.content[0].total.cents").value(6500))
                .andExpect(jsonPath("$.content[0].lines").doesNotExist());
        mockMvc.perform(as("ADMIN", get("/api/v1/invoices").param("status", "DRAFT")))
                .andExpect(jsonPath("$.content[*].id").value(contains(other, second)));
        mockMvc.perform(as("ADMIN", listOf(patient)))
                .andExpect(jsonPath("$.content[*].id").value(contains(second, first)));
        mockMvc.perform(as("ADMIN", listOf(patient).param("status", "ISSUED,VOID")))
                .andExpect(jsonPath("$.content[*].id").value(contains(first)));
        mockMvc.perform(as("ADMIN", get("/api/v1/invoices").param("size", "1").param("page", "1")))
                .andExpect(jsonPath("$.content[*].id").value(contains(second)))
                .andExpect(jsonPath("$.page.totalElements").value(3));
        mockMvc.perform(as("PATIENT", listOf(patient)))
                .andExpect(jsonPath("$.content[*].id").value(contains(first)))
                .andExpect(jsonPath("$.content[0].number").value("2027-000001"));
    }

    @ParameterizedTest
    @CsvSource({"size, 0", "size, 101", "page, -1", "page, 2147483647", "status, LOST", "patientId, me"})
    void aListThatCannotExistIsRefused(String name, String value) throws Exception {
        mockMvc.perform(as("ADMIN", get("/api/v1/invoices").param(name, value))).andExpect(status().isBadRequest());
    }

    @Test
    void thePriceListHasOnePriceForEachTypeOfVisit() throws Exception {
        mockMvc.perform(as("ADMIN", get("/api/v1/invoices/prices")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(15))
                .andExpect(jsonPath("$.content[?(@.code == 'LAB-DRAW')].unitPrice.cents")
                        .value(hasItem(1200)))
                .andExpect(jsonPath("$.content[?(@.visitType != null)].visitType")
                        .value(contains("AMBULATORY", "EMERGENCY", "INPATIENT", "VIRTUAL")));
    }

    @Test
    void onlyWhatIsInThePriceListCanBeCharged() throws Exception {
        String id = draft(patient);
        jdbc.sql("""
                INSERT INTO price (code, description, unit_amount, currency)
                VALUES ('TEST-USD', 'Something in dollars', 100, 'USD')""").update();
        try {
            addLine(id, "NOT-A-CODE", 1)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("The price list has no NOT-A-CODE"));
            addLine(id, "TEST-USD", 1)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("TEST-USD is in USD")));
        } finally {
            jdbc.sql("DELETE FROM price WHERE code = 'TEST-USD'").update();
        }
        open(id).andExpect(jsonPath("$.lines.length()").value(1));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"code\": \"ECG\"}",
                "{\"code\": \" \", \"quantity\": 1}",
                "{\"code\": \"ECG\", \"quantity\": 0}",
                "{\"code\": \"ECG\", \"quantity\": 1000}",
                "{\"code\": \"ECG\", \"quantity\": 1.5}"
            })
    void anImpossibleLineIsRefused(String body) throws Exception {
        String id = draft(patient);

        change(post("/api/v1/invoices/{id}/lines", id), body).andExpect(status().isBadRequest());
    }

    @Test
    void whoMakesAnInvoiceVoidHasToSayWhy() throws Exception {
        String id = draft(patient);

        makeVoid(id, " ").andExpect(status().isBadRequest());

        open(id).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void anInvoiceThatDoesNotExistIsNotFound() throws Exception {
        String nothing = UUID.randomUUID().toString();

        open(nothing).andExpect(status().isNotFound());
        addLine(nothing, "ECG", 1).andExpect(status().isNotFound());
        removeLine(nothing, nothing).andExpect(status().isNotFound());
        issue(nothing).andExpect(status().isNotFound());
        makeVoid(nothing, "typo").andExpect(status().isNotFound());

        assertThat(invoices.count()).isZero();
    }

    private String draft(UUID patientId) {
        Invoice draft = Invoice.builder()
                .encounterId(UUID.randomUUID())
                .patientId(patientId)
                .currency("EUR")
                .build();
        draft.addLine(prices.findById("VISIT-AMB").orElseThrow(), 1);
        return invoices.saveAndFlush(draft).getId().toString();
    }

    private void changePrice(String code, long cents) {
        jdbc.sql("UPDATE price SET unit_amount = :cents WHERE code = :code")
                .param("cents", cents)
                .param("code", code)
                .update();
    }

    private ResultActions open(String id) throws Exception {
        return mockMvc.perform(as("ADMIN", get("/api/v1/invoices/{id}", id)));
    }

    private ResultActions addLine(String id, String code, int quantity) throws Exception {
        return change(post("/api/v1/invoices/{id}/lines", id), """
                {"code": "%s", "quantity": %d}""".formatted(code, quantity));
    }

    private ResultActions removeLine(String id, String line) throws Exception {
        return mockMvc.perform(as("ADMIN", delete("/api/v1/invoices/{id}/lines/{line}", id, line)));
    }

    private ResultActions issue(String id) throws Exception {
        return mockMvc.perform(as("ADMIN", post("/api/v1/invoices/{id}/issue", id)));
    }

    private ResultActions makeVoid(String id, String reason) throws Exception {
        return change(post("/api/v1/invoices/{id}/void", id), """
                {"reason": "%s"}""".formatted(reason));
    }

    private ResultActions change(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(
                as("ADMIN", request).contentType("application/json").content(body));
    }

    private static MockHttpServletRequestBuilder listOf(UUID patientId) {
        return get("/api/v1/invoices").param("patientId", patientId.toString());
    }

    private static String bodyOf(ResultActions answer) throws Exception {
        return answer.andReturn().getResponse().getContentAsString();
    }

    private static MockHttpServletRequestBuilder as(String roles, MockHttpServletRequestBuilder request) {
        GrantedAuthority[] authorities = Stream.of(roles.split(","))
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toArray(GrantedAuthority[]::new);
        return request.with(jwt().authorities(authorities));
    }
}
