package com.yahyaelomari.healthpack.billing.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.billing.api.dto.AnswerClaimRequest;
import com.yahyaelomari.healthpack.billing.api.dto.SubmitClaimRequest;
import com.yahyaelomari.healthpack.billing.domain.ClaimDecision;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.service.ClaimService;
import com.yahyaelomari.healthpack.billing.support.AbstractPaymentTest;
import com.yahyaelomari.healthpack.common.security.IdentityUnavailableException;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** From the request to the database and to the stand-in for Stripe. What happens after a failure is PaymentSagaTest. */
@ExtendWith(OutputCaptureExtension.class)
class PaymentApiTest extends AbstractPaymentTest {

    private static final String WEBHOOK = "/api/v1/webhooks/stripe";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClaimService claims;

    @Test
    void aPatientPaysAndSeesThatItIsPaid() throws Exception {
        UUID invoice = issued();

        String payment = JsonPath.read(
                start(invoice)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.url").value("https://checkout.example/cs_test_1"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.paymentId");
        STRIPE.pay("cs_test_1");
        webhook(STRIPE.event("evt_1", "checkout.session.completed", "cs_test_1"))
                .andExpect(status().isOk());

        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}", invoice)))
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.total.cents").value(VISIT_CENTS))
                .andExpect(jsonPath("$.amountDue.cents").value(0));
        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}/payments", invoice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(payment))
                .andExpect(jsonPath("$.content[0].invoiceId").value(invoice.toString()))
                .andExpect(jsonPath("$.content[0].status").value("PAID"))
                .andExpect(jsonPath("$.content[0].amount.cents").value(VISIT_CENTS))
                .andExpect(jsonPath("$.content[0].sessionId").value("cs_test_1"))
                .andExpect(jsonPath("$.content[0].paidAt").value("2026-07-01T10:00:00Z"));
    }

    @Test
    void nobodyPaysForSomebodyElseOrSeesTheirPayments() throws Exception {
        UUID invoice = issued();
        when(logins.patientOf(any())).thenReturn(Optional.of(UUID.randomUUID()));

        start(invoice).andExpect(status().isNotFound());
        mockMvc.perform(as("PATIENT", get("/api/v1/invoices/{id}/payments", invoice)))
                .andExpect(status().isNotFound());
        // An administrator who is a patient here too opens every invoice, but pays only their own ones
        mockMvc.perform(post("/api/v1/invoices/{id}/payments", invoice)
                        .with(jwt().authorities(roles("ADMIN", "PATIENT"))))
                .andExpect(status().isNotFound());
        assertThat(STRIPE.requests()).isEmpty();
    }

    @Test
    void aPatientDoesNotKnowOfADraft() throws Exception {
        start(draft()).andExpect(status().isNotFound());
        start(UUID.randomUUID()).andExpect(status().isNotFound());
    }

    @Test
    void withoutIdentityServiceNobodyPays() throws Exception {
        UUID invoice = issued();
        when(logins.patientOf(any())).thenThrow(new IdentityUnavailableException(null));

        start(invoice).andExpect(status().isServiceUnavailable());
        assertThat(STRIPE.requests()).isEmpty();
    }

    @Test
    void theAnswerSaysWhyItCantBePaid() throws Exception {
        UUID claimed = issued();
        claims.submit(claimed, new SubmitClaimRequest("Invented Insurance", "M-1"));
        start(claimed)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("waiting for the insurer's answer")));

        UUID voided = issued();
        invoiceService.markVoid(voided, "a mistake");
        start(voided)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("nothing to pay")));
    }

    /** The insurer pays the rest. No card can pay less than half a euro. */
    @Test
    void aRestThatIsTooSmallForACardIsExplained() throws Exception {
        UUID invoice = issuedAndCoveredExceptFor(49);

        start(invoice)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("too small to pay by card")))
                .andExpect(jsonPath("$.detail").value(containsString("ask the clinic")));
        assertThat(payments.count()).isZero();
        assertThat(STRIPE.requests()).isEmpty();

        start(issuedAndCoveredExceptFor(50)).andExpect(status().isOk());
    }

    private UUID issuedAndCoveredExceptFor(long cents) {
        UUID invoice = issued();
        UUID claim =
                claims.submit(invoice, new SubmitClaimRequest("Invented Insurance", "M-1")).id();
        claims.answer(claim, new AnswerClaimRequest(ClaimDecision.ACCEPTED, VISIT_CENTS - cents, null));
        return invoice;
    }

    @Test
    void aStripeThatIsDownOrRefusesIsExplained() throws Exception {
        UUID invoice = issued();
        STRIPE.answersOnly(500);
        start(invoice)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(containsString("try again in a few minutes")));

        STRIPE.answersOnly(400);
        start(invoice)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value(containsString("ask the clinic")))
                .andExpect(jsonPath("$.detail").value(not(containsString("invented"))));
    }

    @Test
    void anAdministratorFindsThePaymentsThatNeedAPerson() throws Exception {
        UUID invoice = issued();
        STRIPE.answersOnly(400);
        start(invoice).andExpect(status().isBadGateway());
        String failed = payments.findAll().getFirst().getId().toString();
        STRIPE.worksAgain();
        passes(Duration.ofMinutes(1));
        start(invoice).andExpect(status().isOk());

        mockMvc.perform(as("ADMIN", get("/api/v1/payments?status=FAILED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains(failed)))
                .andExpect(jsonPath("$.content[0].sessionId").value(nullValue()));
        mockMvc.perform(as("ADMIN", get("/api/v1/payments")))
                .andExpect(jsonPath("$.content[*].status").value(contains("WAITING", "FAILED")));
        mockMvc.perform(as("ADMIN", get("/api/v1/payments?size=1&page=1")))
                .andExpect(jsonPath("$.content[*].status").value(contains("FAILED")))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        mockMvc.perform(as("ADMIN", get("/api/v1/invoices/{id}/payments", invoice)))
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=0", "size=101", "page=-1", "page=1000001", "status=NONSENSE", "size=x"})
    void aListThatMakesNoSenseIsRefused(String query) throws Exception {
        mockMvc.perform(as("ADMIN", get("/api/v1/payments?" + query))).andExpect(status().isBadRequest());
    }

    // ── What Stripe sends ────────────────────────────────────────────────────

    @Test
    void anEventWithoutAGoodSignatureChangesNothing() throws Exception {
        UUID invoice = issued();
        start(invoice);
        STRIPE.pay("cs_test_1");
        String event = STRIPE.event("evt_1", "checkout.session.completed", "cs_test_1");

        mockMvc.perform(post(WEBHOOK).content(event)).andExpect(status().isBadRequest());
        mockMvc.perform(post(WEBHOOK).content(event).header("Stripe-Signature", "t=1,v1=00"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(WEBHOOK)
                        .content(event)
                        .header("Stripe-Signature", signatureOf(event, now().minus(Duration.ofMinutes(6)))))
                .andExpect(status().isBadRequest());

        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.ISSUED);
        assertThat(seenEvents()).isZero();

        // The refusals didn't use up the event
        webhook(event).andExpect(status().isOk());
        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.PAID);
    }

    @Test
    void anEventThatWeDontNeedIsAnsweredAndForgotten() throws Exception {
        start(issued());

        webhook(STRIPE.event("evt_1", "payment_intent.created", "cs_test_1")).andExpect(status().isOk());

        assertThat(seenEvents()).isZero();
        assertThat(payments.findAll()).extracting("status").containsExactly(PaymentStatus.WAITING);
    }

    /**
     * Another system of the clinic can use the same Stripe account, for example to save a card for later. Such a page
     * has no amount and no currency, and any answer but a 200 makes Stripe send its event again for days.
     */
    @ParameterizedTest
    @ValueSource(strings = {"null", "\"their-id\"", "\"22222222-2222-4222-8222-222222222222\""})
    void aPageThatIsNotOursIsPassedOverWhateverItLacks(String reference) throws Exception {
        String event = """
                {"id": "evt_1", "object": "event", "type": "checkout.session.completed", "api_version": "2024-06-20",
                 "data": {"object": {"id": "cs_theirs", "object": "checkout.session", "client_reference_id": %s}}}""".formatted(reference);

        webhook(event).andExpect(status().isOk());

        assertThat(facts()).isEmpty();
    }

    @Test
    void anEventThatIsTooLongIsNotReadToItsEnd() throws Exception {
        String endless = " ".repeat(256 * 1024 + 1);

        webhook(endless).andExpect(status().isBadRequest());
    }

    /** Stripe tells us who paid. That stays out of our logs, and so does the whole event. */
    @Test
    void whoPaidIsInNoLog(CapturedOutput log) throws Exception {
        start(issued());
        STRIPE.pay("cs_test_1");
        STRIPE.change("cs_test_1", "customer_email", "zoe@example.org");
        String event = STRIPE.event("evt_1", "checkout.session.completed", "cs_test_1");

        mockMvc.perform(post(WEBHOOK).content(event).header("Stripe-Signature", "t=1,v1=00"));
        webhook(event).andExpect(status().isOk());

        assertThat(log.getAll()).doesNotContain("zoe@example.org");
    }

    private long seenEvents() {
        return jdbc.sql("SELECT count(*) FROM stripe_event").query(Long.class).single();
    }

    private ResultActions start(UUID invoice) throws Exception {
        return mockMvc.perform(as("PATIENT", post("/api/v1/invoices/{id}/payments", invoice)));
    }

    private ResultActions webhook(String event) throws Exception {
        return mockMvc.perform(post(WEBHOOK)
                .contentType(MediaType.APPLICATION_JSON)
                .content(event)
                .header("Stripe-Signature", signatureOf(event)));
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(roles(role)));
    }

    private static GrantedAuthority[] roles(String... names) {
        return Stream.of(names)
                .map(name -> new SimpleGrantedAuthority("ROLE_" + name))
                .toArray(GrantedAuthority[]::new);
    }
}
