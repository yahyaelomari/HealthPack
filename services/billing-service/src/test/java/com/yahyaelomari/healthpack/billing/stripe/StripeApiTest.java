package com.yahyaelomari.healthpack.billing.stripe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.yahyaelomari.healthpack.billing.config.StripeProperties;
import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.exception.PaymentsNotSetUpException;
import com.yahyaelomari.healthpack.billing.exception.StripeRefusedException;
import com.yahyaelomari.healthpack.billing.exception.StripeUnavailableException;
import com.yahyaelomari.healthpack.billing.stripe.CheckoutSession.State;
import com.yahyaelomari.healthpack.billing.support.FakeStripe;
import com.yahyaelomari.healthpack.billing.support.FakeStripe.Request;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Stripe's own library, over real HTTP, against a stand-in for Stripe. */
class StripeApiTest {

    private static final FakeStripe STRIPE = new FakeStripe();
    private static final Money AMOUNT = new Money(6500, "EUR");

    private final UUID paymentId = UUID.randomUUID();
    private final UUID invoiceId = UUID.randomUUID();
    private final StripeApi api = apiWithKey("not-a-real-key");

    @BeforeEach
    void forgetTheLastTest() {
        STRIPE.reset();
    }

    @Test
    void stripeLearnsTheNumberOfTheInvoiceTheAmountAndRandomIdsAndNothingElse() {
        CheckoutSession page = open();

        assertThat(page)
                .isEqualTo(new CheckoutSession(
                        "cs_test_1",
                        "https://checkout.example/cs_test_1",
                        State.OPEN,
                        AMOUNT,
                        null));
        assertThat(STRIPE.requests())
                .containsExactly(new Request(
                        "POST",
                        "/v1/checkout/sessions",
                        "a-key",
                        Map.ofEntries(
                                Map.entry("mode", "payment"),
                                Map.entry("payment_method_types[0]", "card"),
                                Map.entry("adaptive_pricing[enabled]", "false"),
                                Map.entry("client_reference_id", paymentId.toString()),
                                Map.entry("line_items[0][quantity]", "1"),
                                Map.entry("line_items[0][price_data][currency]", "eur"),
                                Map.entry("line_items[0][price_data][unit_amount]", "6500"),
                                Map.entry("line_items[0][price_data][product_data][name]", "Invoice 2026-000214"),
                                Map.entry("success_url", "https://clinic.example/invoices/" + invoiceId + "?paid"),
                                Map.entry("cancel_url", "https://clinic.example/invoices/" + invoiceId))));
    }

    @Test
    void askingAgainOpensNoSecondPage() {
        assertThat(open()).isEqualTo(open());
        assertThat(STRIPE.pages()).hasSize(1);
    }

    @Test
    void anAnswerThatGotLostIsFetchedAgain() {
        STRIPE.losesTheNextAnswer();

        assertThat(open().id()).isEqualTo("cs_test_1");
        assertThat(STRIPE.pages()).hasSize(1);
        assertThat(STRIPE.requests()).hasSize(2);
    }

    /** 401 is a wrong key, 429 too many requests. Both can be different later. */
    @ParameterizedTest
    @ValueSource(ints = {401, 403, 409, 429, 500, 503})
    void aStripeThatCantAnswerNowIsAskedAgainLater(int status) {
        STRIPE.answersOnly(status);

        assertThatExceptionOfType(StripeUnavailableException.class).isThrownBy(this::open);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 402, 404})
    void aNoIsANo(int status) {
        STRIPE.answersOnly(status);

        assertThatExceptionOfType(StripeRefusedException.class).isThrownBy(this::open);
    }

    @Test
    void aStripeThatIsNotThereIsAskedAgainLater() {
        StripeApi nobody = new StripeApi(
                new StripeProperties("not-a-real-key", "", "http://localhost:1", "https://clinic.example/invoices"));

        assertThatExceptionOfType(StripeUnavailableException.class)
                .isThrownBy(() -> nobody.open("a-key", paymentId, invoiceId, "2026-000214", AMOUNT));
    }

    @Test
    void withoutAKeyNothingIsAsked() {
        StripeApi notSetUp = apiWithKey("");

        assertThatExceptionOfType(PaymentsNotSetUpException.class).isThrownBy(notSetUp::requireSetUp);
        assertThatExceptionOfType(PaymentsNotSetUpException.class).isThrownBy(() -> notSetUp.close("cs_test_1"));
        assertThat(STRIPE.requests()).isEmpty();
    }

    @Test
    void anOpenPageIsClosed() {
        String page = open().id();

        assertThat(api.close(page).state()).isEqualTo(State.EXPIRED);
        assertThat(api.close(page).state()).as("a second time").isEqualTo(State.EXPIRED);
        assertThat(STRIPE.pay(page)).isFalse();
    }

    @Test
    void closingAPageTellsThatSomebodyPaid() {
        String page = open().id();
        STRIPE.pay(page);

        CheckoutSession closed = api.close(page);

        assertThat(closed.state()).isEqualTo(State.PAID);
        assertThat(closed.paymentIntentId()).isEqualTo("pi_" + page);
    }

    @Test
    void closingAPageTellsThatSomebodyPaidInThatMoment() {
        String page = open().id();
        STRIPE.somebodyPaysWhileWeClose();

        assertThat(api.close(page).state()).isEqualTo(State.PAID);
    }

    @Test
    void aPageThatIsCompleteWithoutMoneyIsUnclear() {
        String page = open().id();
        STRIPE.change(page, "status", "complete");

        assertThat(api.close(page).state()).isEqualTo(State.UNCLEAR);
    }

    @ParameterizedTest
    @CsvSource({"succeeded, DONE", "pending, PENDING", "requires_action, PENDING", "failed, FAILED", "canceled, FAILED"
    })
    void aRefundIsAskedForOnceAndThenLookedUp(String status, RefundState state) {
        STRIPE.refundsAre(status);

        assertThat(api.refund("a-key", "pi_1")).isEqualTo(state);
        // A day later the key doesn't help any more
        STRIPE.forgetsTheKeys();
        assertThat(api.refund("a-key", "pi_1")).isEqualTo(state);
        assertThat(STRIPE.refunds()).isEqualTo(1);
        assertThat(STRIPE.requests())
                .filteredOn(request -> request.method().equals("POST"))
                .containsExactly(
                        new Request("POST", "/v1/refunds", "refund-a-key", Map.of("payment_intent", "pi_1")));
    }

    /** Since we looked, a person sent it back. The next look finds their refund. */
    @Test
    void moneyThatIsGoingBackAlreadyIsNoFailure() {
        STRIPE.somebodyRefundsWhileWeLook();

        assertThat(api.refund("a-key", "pi_1")).isEqualTo(RefundState.PENDING);
        assertThat(api.refund("a-key", "pi_1")).isEqualTo(RefundState.DONE);
        assertThat(STRIPE.refunds()).isEqualTo(1);
    }

    /** The patient went to their bank, and it takes the money back itself. */
    @Test
    void aRefundThatStripeRefusesNeedsAPerson() {
        assertThatExceptionOfType(StripeRefusedException.class)
                .isThrownBy(() -> api.refund("a-key", "pi_disputed"));
    }

    @Test
    void theKeysAreNotPrinted() {
        StripeProperties settings = new StripeProperties("the-key", "the-secret", "http://localhost", "http://web");

        assertThat(settings.toString()).contains("http://localhost").doesNotContain("the-key", "the-secret");
    }

    private CheckoutSession open() {
        return api.open("a-key", paymentId, invoiceId, "2026-000214", AMOUNT);
    }

    private static StripeApi apiWithKey(String key) {
        return new StripeApi(new StripeProperties(key, "", STRIPE.url(), "https://clinic.example/invoices"));
    }
}
