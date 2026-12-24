package com.yahyaelomari.healthpack.billing.api;

import static com.yahyaelomari.healthpack.billing.support.AtOnce.atOnce;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ca.uhn.fhir.context.FhirContext;
import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.billing.api.dto.ClaimResponse;
import com.yahyaelomari.healthpack.billing.api.dto.PaymentPageResponse;
import com.yahyaelomari.healthpack.billing.api.dto.SubmitClaimRequest;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.service.ClaimService;
import com.yahyaelomari.healthpack.billing.service.PaymentSaga;
import com.yahyaelomari.healthpack.billing.support.AbstractPaymentTest;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.Coverage;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Insurers are asked to pay, and their answer decides what is left for the patient. */
@ExtendWith(OutputCaptureExtension.class)
class ClaimApiTest extends AbstractPaymentTest {

    private static final String MEMBER = "M-4711-0815";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClaimService claims;

    @Autowired
    private PaymentSaga saga;

    @Test
    void anInsurerPaysAPartAndThePatientTheRest() throws Exception {
        UUID invoice = issued();
        String claim = idOf(submit(invoice)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN")));

        answer(claim, """
                {"decision": "ACCEPTED", "coveredCents": 5000, "reason": "the patient pays 15 euros"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.coveredCents").value(5000));

        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}", invoice)))
                .andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.total.cents").value(6500))
                .andExpect(jsonPath("$.covered.cents").value(5000))
                .andExpect(jsonPath("$.amountDue.cents").value(1500));
        saga.start(invoice);
        assertThat(STRIPE.of("cs_test_1", "amount_total")).isEqualTo(1500L);
        assertThat(facts()).containsExactly("claim.submitted", "claim.answered");
    }

    /** The insurer paid, so there is no receipt for the patient, and no thanks for a payment. */
    @ParameterizedTest
    @ValueSource(longs = {6500, 6501, Long.MAX_VALUE})
    void whenNothingIsLeftTheInvoiceIsPaid(long covered) throws Exception {
        UUID invoice = issued();
        String claim = idOf(submit(invoice));

        answer(claim, "{\"decision\": \"ACCEPTED\", \"coveredCents\": " + covered + "}")
                .andExpect(status().isOk());

        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice(invoice).amountDue().cents()).isZero();
        assertThat(invoice(invoice).covered().cents()).isEqualTo(6500);
        assertThat(facts()).containsExactly("claim.submitted", "claim.answered", "invoice.paid");
        assertThat(commands()).isEmpty();
    }

    @Test
    void afterANoThePatientPaysEverythingOrAnotherInsurerIsAsked() throws Exception {
        UUID invoice = issued();
        answer(idOf(submit(invoice)), "{\"decision\": \"DENIED\", \"reason\": \"not insured any more\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DENIED"))
                .andExpect(jsonPath("$.coveredCents").isEmpty());
        assertThat(invoice(invoice).amountDue().cents()).isEqualTo(6500);

        answer(idOf(submit(invoice)), "{\"decision\": \"ACCEPTED\", \"coveredCents\": 1000}")
                .andExpect(status().isOk());
        answer(idOf(submit(invoice)), "{\"decision\": \"ACCEPTED\", \"coveredCents\": 2000}")
                .andExpect(status().isOk());

        assertThat(invoice(invoice).amountDue().cents()).isEqualTo(3500);
    }

    @Test
    void aClaimIsAnsweredOnce() throws Exception {
        UUID invoice = issued();
        String claim = idOf(submit(invoice));
        answer(claim, "{\"decision\": \"ACCEPTED\", \"coveredCents\": 1000}").andExpect(status().isOk());

        answer(claim, "{\"decision\": \"ACCEPTED\", \"coveredCents\": 1000}").andExpect(status().isConflict());
        answer(claim, "{\"decision\": \"DENIED\"}").andExpect(status().isConflict());

        assertThat(invoice(invoice).amountDue().cents()).isEqualTo(5500);
        answer(UUID.randomUUID().toString(), "{\"decision\": \"DENIED\"}").andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"decision\": \"MAYBE\"}",
                "{\"decision\": \"ACCEPTED\"}",
                "{\"decision\": \"ACCEPTED\", \"coveredCents\": 0}",
                "{\"decision\": \"ACCEPTED\", \"coveredCents\": -1}",
                "{\"decision\": \"ACCEPTED\", \"coveredCents\": 10.5}",
                "{\"decision\": \"DENIED\", \"coveredCents\": 100}"
            })
    void anAnswerThatMakesNoSenseIsRefused(String body) throws Exception {
        UUID invoice = issued();
        String claim = idOf(submit(invoice));

        answer(claim, body).andExpect(status().isBadRequest());

        assertThat(invoice(invoice).amountDue().cents()).isEqualTo(6500);
    }

    @Test
    void onlyAnInvoiceThatIsToBePaidCanBeClaimed() throws Exception {
        UUID voided = issued();
        invoiceService.markVoid(voided, "a mistake");

        submit(draft()).andExpect(status().isConflict());
        submit(voided).andExpect(status().isConflict());
        submit(UUID.randomUUID()).andExpect(status().isNotFound());
    }

    @Test
    void twoInsurersAreNotAskedAtTheSameTime() throws Exception {
        UUID invoice = issued();
        submit(invoice).andExpect(status().isOk());

        submit(invoice)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("waits for its answer")));
    }

    @Test
    void noInsurerIsAskedWhileThePatientPays() throws Exception {
        UUID invoice = issued();
        saga.start(invoice);

        submit(invoice)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("right now")));
    }

    @RepeatedTest(5)
    void aClaimAndAPaymentAtTheSameMoment() throws Exception {
        UUID invoice = issued();

        List<Object> results = atOnce(
                () -> saga.start(invoice),
                () -> claims.submit(invoice, new SubmitClaimRequest("Invented Insurance", MEMBER)));

        assertThat(results).hasAtLeastOneElementOfType(StatusConflictException.class);
        assertThat(results.getFirst() instanceof PaymentPageResponse)
                .isNotEqualTo(results.getLast() instanceof ClaimResponse);
    }

    @Test
    void aClaimedInvoiceIsNotMadeVoid() throws Exception {
        UUID invoice = issued();
        String claim = idOf(submit(invoice));

        makeVoid(invoice)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("An insurer is looking at")));
        answer(claim, "{\"decision\": \"DENIED\"}");
        makeVoid(invoice)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountDue.cents").value(0));
    }

    @Test
    void thePatientSeesTheirClaimsAndNobodyElseDoes() throws Exception {
        UUID invoice = issued();
        String first = idOf(submit(invoice));
        answer(first, "{\"decision\": \"DENIED\", \"reason\": \"not insured any more\"}");

        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}/claims", invoice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains(first)))
                .andExpect(jsonPath("$.content[0].insurer").value("Invented Insurance"))
                .andExpect(jsonPath("$.content[0].memberNumber").value(MEMBER))
                .andExpect(jsonPath("$.content[0].reason").value("not insured any more"));
        mockMvc.perform(as("ADMIN", get("/api/v1/invoices/{id}/claims?size=101", invoice)))
                .andExpect(status().isBadRequest());

        when(logins.patientOf(any())).thenReturn(Optional.of(UUID.randomUUID()));
        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}/claims", invoice)))
                .andExpect(status().isNotFound());
        mockMvc.perform(as("ADMIN", get("/api/v1/invoices/{id}/claims", invoice)))
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"insurer": "Invented Insurance"}
            {"memberNumber": "M-4711-0815"}
            {"insurer": " ", "memberNumber": "M-4711-0815"}
            {"insurer": "Invented Insurance", "memberNumber": "0123456789012345678901234567890123456789012345678901234567890123x"}
            """)
    void aClaimNeedsAnInsurerAndANumber(String body) throws Exception {
        mockMvc.perform(as("ADMIN", post("/api/v1/invoices/{id}/claims", issued()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theMemberNumberIsInNoLogAndNoFact(CapturedOutput log) throws Exception {
        UUID invoice = issued();
        answer(idOf(submit(invoice)), "{\"decision\": \"ACCEPTED\", \"coveredCents\": 1000}");
        submit(invoice);
        submit(invoice).andExpect(status().isConflict());

        assertThat(log.getAll()).doesNotContain(MEMBER);
        assertThat(wholeFacts().toString()).contains("claim.submitted").doesNotContain(MEMBER, "Invented", "ents");
        assertThat(new SubmitClaimRequest("Invented Insurance", MEMBER).toString())
                .doesNotContain(MEMBER);
    }

    @Test
    void anInsurerCanReadAClaimInFhir() throws Exception {
        UUID invoice = issued();
        String id = idOf(submit(invoice));

        String json = mockMvc.perform(as("ADMIN", get("/api/v1/claims/{id}/fhir", id)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/fhir+json"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        Claim claim = FhirContext.forR4Cached().newJsonParser().parseResource(Claim.class, json);
        assertThat(claim.getIdElement().getIdPart()).isEqualTo(id);
        assertThat(claim.getStatus()).isEqualTo(Claim.ClaimStatus.ACTIVE);
        assertThat(claim.getUse()).isEqualTo(Claim.Use.CLAIM);
        assertThat(claim.getIdentifierFirstRep().getValue()).isEqualTo("2026-000001");
        assertThat(claim.getPatient().getReference()).isEqualTo("Patient/" + patient);
        assertThat(claim.getCreated()).isEqualTo(now());
        assertThat(claim.getInsurer().getDisplay()).isEqualTo("Invented Insurance");
        assertThat(claim.getTotal().getValue()).isEqualByComparingTo("65.00");
        assertThat(claim.getTotal().getCurrency()).isEqualTo("EUR");
        assertThat(claim.getItem()).singleElement().satisfies(item -> {
            assertThat(item.getProductOrService().getCodingFirstRep().getCode()).isEqualTo("VISIT-AMB");
            assertThat(item.getQuantity().getValue()).isEqualByComparingTo("1");
            assertThat(item.getNet().getValue()).isEqualByComparingTo("65.00");
            assertThat(item.getEncounterFirstRep().getReference())
                    .isEqualTo("Encounter/" + invoice(invoice).encounterId());
        });
        assertThat(claim.getContained()).singleElement().isInstanceOfSatisfying(Coverage.class, insurance -> {
            assertThat(insurance.getSubscriberId()).isEqualTo(MEMBER);
            assertThat(insurance.getPayorFirstRep().getDisplay()).isEqualTo("Invented Insurance");
        });
        mockMvc.perform(as("ADMIN", get("/api/v1/claims/{id}/fhir", UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    private ResultActions submit(UUID invoice) throws Exception {
        return mockMvc.perform(as("ADMIN", post("/api/v1/invoices/{id}/claims", invoice))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"insurer\": \"Invented Insurance\", \"memberNumber\": \"" + MEMBER + "\"}"));
    }

    private ResultActions answer(String claim, String body) throws Exception {
        return mockMvc.perform(as("ADMIN", post("/api/v1/claims/{id}/answer", claim))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions makeVoid(UUID invoice) throws Exception {
        return mockMvc.perform(as("ADMIN", post("/api/v1/invoices/{id}/void", invoice))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": \"a mistake\"}"));
    }

    private static String idOf(ResultActions answer) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
