package com.yahyaelomari.healthpack.billing.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.billing.api.dto.AnswerClaimRequest;
import com.yahyaelomari.healthpack.billing.api.dto.SubmitClaimRequest;
import com.yahyaelomari.healthpack.billing.domain.ClaimDecision;
import com.yahyaelomari.healthpack.billing.service.ClaimService;
import com.yahyaelomari.healthpack.billing.service.PaymentSaga;
import com.yahyaelomari.healthpack.billing.stripe.StripeEventReader;
import com.yahyaelomari.healthpack.billing.support.AbstractPaymentTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** What the other services get, compared with the examples in healthpack-proto that their own tests read. */
class PaymentContractTest extends AbstractPaymentTest {

    private static final JsonMapper JSON = JsonMapper.shared();

    @Autowired
    private ClaimService claims;

    @Autowired
    private PaymentSaga saga;

    @Autowired
    private StripeEventReader reader;

    @Test
    void theFactsAboutClaimsAndPaymentsLookLikeTheExamples() throws IOException {
        UUID invoice = issued();
        UUID claim = claims.submit(invoice, new SubmitClaimRequest("Invented Insurance", "M-1"))
                .id();
        claims.answer(claim, new AnswerClaimRequest(ClaimDecision.ACCEPTED, 1000L, "a private reason"));
        pay(invoice);

        List<JsonNode> examples = example("events/invoices.json")
                .valueStream()
                .filter(fact -> Set.of("claim.submitted", "claim.answered", "invoice.paid")
                        .contains(fact.get("type").asString()))
                .toList();
        List<JsonNode> published = wholeFacts();
        assertThat(published.stream().map(PaymentContractTest::shapeOf))
                .isEqualTo(examples.stream().map(PaymentContractTest::shapeOf).toList());
        assertThat(published).hasSize(3).allSatisfy(fact -> {
            assertThat(fact.get("subject").asString()).isEqualTo(invoice.toString());
            assertThat(fact.at("/data/patientId").asString()).isEqualTo(patient.toString());
            assertThat(fact.at("/data/encounterId").asString())
                    .isEqualTo(invoice(invoice).encounterId().toString());
        });
        assertThat(published.getFirst().at("/data/claimId").asString()).isEqualTo(claim.toString());
        assertThat(published.toString()).doesNotContain("cents", "private", "M-1", "Invented");
    }

    @Test
    void theMessageToThePatientHasTheFieldsThatNotificationServiceReads() throws IOException {
        UUID invoice = issued();
        UUID payment = pay(invoice);

        JsonNode message = sentTo("notify.send");

        assertThat(message.propertyNames())
                .isEqualTo(example("messages/notify-send.json").propertyNames());
        assertThat(message).isEqualTo(JSON.readTree("""
                {"dedupeKey": "payment-received:%s", "recipientType": "PATIENT", "recipientId": "%s",
                 "template": "PAYMENT_RECEIVED", "priority": "ROUTINE", "variables": {"invoice": "2026-000001"},
                 "expiresAt": null}""".formatted(payment, patient)));
    }

    @Test
    void theReceiptSaysWhatWasPaidAndWhatTheInsurerTookOver() throws IOException {
        UUID invoice = issued();
        UUID claim = claims.submit(invoice, new SubmitClaimRequest("Invented Insurance", "M-1"))
                .id();
        claims.answer(claim, new AnswerClaimRequest(ClaimDecision.ACCEPTED, 1000L, "a private reason"));
        UUID payment = pay(invoice);

        JsonNode receipt = sentTo("pdf.render");

        assertThat(receipt).isEqualTo(JSON.readTree("""
                {"idempotencyKey": "receipt:%s", "type": "RECEIPT", "patientId": "%s",
                 "content": {
                    "number": "2026-000001", "issuedOn": "2026-07-01", "paidAt": "2026-07-01T10:00:00Z",
                    "currency": "EUR",
                    "lines": [{"description": "Visit at the clinic", "quantity": 1, "unitCents": 6500, "totalCents": 6500}],
                    "totalCents": 6500, "coveredCents": 1000, "paidCents": 5500, "timeZone": "UTC"}}""".formatted(payment, patient)));
        JsonNode example = example("messages/pdf-render-receipt.json");
        assertThat(receipt.propertyNames()).isEqualTo(example.propertyNames());
        assertThat(receipt.at("/content").propertyNames())
                .isEqualTo(example.at("/content").propertyNames());
        assertThat(receipt.at("/content/lines/0").propertyNames())
                .isEqualTo(example.at("/content/lines/0").propertyNames());
    }

    private UUID pay(UUID invoice) {
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.pay("cs_test_1");
        String event = STRIPE.event("evt_1", "checkout.session.completed", "cs_test_1");
        reader.read(event.getBytes(StandardCharsets.UTF_8), signatureOf(event)).ifPresent(saga::take);
        return payment;
    }

    private JsonNode sentTo(String queue) {
        return JSON.readTree(jdbc.sql("SELECT data FROM outbox_message WHERE queue = :queue")
                .param("queue", queue)
                .query(String.class)
                .single());
    }

    /** Which fields it has, and what doesn't differ from one to the next. */
    private static List<Object> shapeOf(JsonNode fact) {
        ObjectNode constant = ((ObjectNode) fact.deepCopy())
                .without(List.of("id", "time", "correlationid", "actor", "subject", "data"));
        return List.of(constant, Set.copyOf(fact.get("data").propertyNames()));
    }

    private static JsonNode example(String file) throws IOException {
        return JSON.readTree(new ClassPathResource(file).getInputStream());
    }
}
