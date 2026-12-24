package com.yahyaelomari.healthpack.billing.service;

import static com.yahyaelomari.healthpack.billing.support.AtOnce.atOnce;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.yahyaelomari.healthpack.billing.api.dto.PaymentPageResponse;
import com.yahyaelomari.healthpack.billing.api.dto.SubmitClaimRequest;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.exception.InvoiceNotFoundException;
import com.yahyaelomari.healthpack.billing.exception.StripeRefusedException;
import com.yahyaelomari.healthpack.billing.exception.StripeUnavailableException;
import com.yahyaelomari.healthpack.billing.stripe.CheckoutSession;
import com.yahyaelomari.healthpack.billing.stripe.RefundState;
import com.yahyaelomari.healthpack.billing.stripe.StripeEvent;
import com.yahyaelomari.healthpack.billing.stripe.StripeEventReader;
import com.yahyaelomari.healthpack.billing.stripe.StripeGateway;
import com.yahyaelomari.healthpack.billing.support.AbstractPaymentTest;
import com.yahyaelomari.healthpack.billing.support.FakeStripe.Request;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Each step of the saga failing, coming twice, coming late, and the service crashing after each commit. A crash is a step
 * that is called without the ones after it; then the scheduled job has to find out the rest.
 */
@ExtendWith(OutputCaptureExtension.class)
class PaymentSagaTest extends AbstractPaymentTest {

    private static final String COMPLETED = "checkout.session.completed";
    private static final String EXPIRED = "checkout.session.expired";

    @Autowired
    private PaymentSaga saga;

    @Autowired
    private PaymentSteps steps;

    @Autowired
    private PaymentCheck job;

    @Autowired
    private StripeGateway gateway;

    @Autowired
    private StripeEventReader reader;

    @Autowired
    private ClaimService claims;

    @Autowired
    private MeterRegistry meters;

    // ── Everything goes well ─────────────────────────────────────────────────

    @Test
    void aPatientPaysAndGetsAReceiptAndAMessage() {
        UUID invoice = issued();

        PaymentPageResponse page = saga.start(invoice);
        assertThat(page.url()).isEqualTo("https://checkout.example/cs_test_1");
        assertThat(statusOf(page.paymentId())).isEqualTo(PaymentStatus.WAITING);
        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.ISSUED);

        STRIPE.pay("cs_test_1");
        tell("evt_1", COMPLETED, "cs_test_1");

        assertPaid(invoice, page.paymentId());
        assertThat(invoice(invoice).amountDue()).isEqualTo(new Money(0, "EUR"));
        assertThat(payment(page.paymentId()).getPaidAt()).isEqualTo(now());
        assertThat(payment(page.paymentId()).getAmount()).isEqualTo(new Money(VISIT_CENTS, "EUR"));
    }

    @Test
    void aSecondClickGetsTheSamePage() {
        UUID invoice = issued();

        assertThat(saga.start(invoice)).isEqualTo(saga.start(invoice));
        assertThat(STRIPE.pages()).hasSize(1);
    }

    @Test
    void twoClicksAtOnceGetTheSamePage() throws Exception {
        UUID invoice = issued();

        List<Object> answers = atOnce(() -> saga.start(invoice), () -> saga.start(invoice));

        assertThat(answers).hasOnlyElementsOfType(PaymentPageResponse.class);
        assertThat(answers.getFirst()).isEqualTo(answers.getLast());
        assertThat(STRIPE.pages()).hasSize(1);
        assertThat(payments.count()).isEqualTo(1);
    }

    // ── What can't be paid ───────────────────────────────────────────────────

    @Test
    void onlyAnInvoiceThatWasIssuedAndIsNotSettledCanBePaid() {
        UUID draft = draft();
        UUID voided = issued();
        invoiceService.markVoid(voided, "a mistake");
        UUID paid = issued();
        pay(paid);

        for (UUID invoice : List.of(draft, voided, paid)) {
            assertThatExceptionOfType(StatusConflictException.class).isThrownBy(() -> saga.start(invoice));
        }
        UUID unknown = UUID.randomUUID();
        assertThatExceptionOfType(InvoiceNotFoundException.class).isThrownBy(() -> saga.start(unknown));
    }

    // ── A step fails, or the service crashes after it ────────────────────────

    @Test
    void aCrashBeforeStripeWasAskedLosesNothing() {
        UUID invoice = issued();
        UUID payment = steps.begin(invoice).id();

        job.goOnWithAll();
        assertThat(statusOf(payment)).as("a request may still be asking").isEqualTo(PaymentStatus.STARTED);

        passes(Duration.ofMinutes(1));
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);
        assertThat(saga.start(invoice).paymentId()).isEqualTo(payment);
    }

    @Test
    void aCrashBeforeStripesAnswerWasSavedOpensNoSecondPage() {
        UUID payment = steps.begin(issued()).id();
        CheckoutSession lost = ask(payment);

        passes(Duration.ofMinutes(1));
        job.goOnWithAll();

        assertThat(STRIPE.pages()).containsExactly(lost.id());
        assertThat(payment(payment).getSessionId()).isEqualTo(lost.id());
        assertThat(payment(payment).getPageUrl()).isEqualTo(lost.url());
    }

    @Test
    void aClickAfterAFailureGoesOnWithTheSamePayment() {
        UUID invoice = issued();
        STRIPE.answersOnly(503);
        assertThatExceptionOfType(StripeUnavailableException.class).isThrownBy(() -> saga.start(invoice));
        UUID payment = steps.openPaymentOf(invoice).orElseThrow().id();

        STRIPE.worksAgain();

        assertThat(saga.start(invoice).paymentId()).isEqualTo(payment);
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);
    }

    /** Too many requests isn't an answer that Stripe keeps, and a new key could open a second page for nothing. */
    @ParameterizedTest
    @CsvSource({"429, 1", "500, 2", "503, 2"})
    void onlyAnErrorOfStripesOwnNeedsANewKey(int status, int keys) {
        UUID invoice = issued();
        STRIPE.answersOnly(status);
        assertThatExceptionOfType(StripeUnavailableException.class).isThrownBy(() -> saga.start(invoice));

        STRIPE.worksAgain();
        saga.start(invoice);

        assertThat(STRIPE.requests().stream().map(Request::key).distinct()).hasSize(keys);
        assertThat(STRIPE.pages()).hasSize(1);
    }

    @Test
    void twoClicksThatGotTheSameErrorTakeOneNewKey() {
        PaymentState payment = steps.begin(issued());

        steps.takeNewKey(payment.id(), payment.key());
        String next = steps.find(payment.id()).key();
        steps.takeNewKey(payment.id(), payment.key());

        assertThat(steps.find(payment.id()).key()).isEqualTo(next).isNotEqualTo(payment.key());
    }

    @Test
    void aCrashBeforeTheNewKeyWasSavedCostsOnlyOneMoreTry() {
        UUID payment = steps.begin(issued()).id();
        STRIPE.answersOnly(500);
        assertThatExceptionOfType(StripeUnavailableException.class).isThrownBy(() -> ask(payment));
        STRIPE.worksAgain();

        passes(Duration.ofMinutes(1));
        job.goOnWithAll();
        assertThat(statusOf(payment)).as("the old key gets the old error").isEqualTo(PaymentStatus.STARTED);

        passes(Duration.ofMinutes(1));
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);
    }

    /** Stripe made a page, but told us about an error. Nobody saw that page, and one day it runs out. */
    @Test
    void theEndOfAPageThatWeNeverHeardOfDoesNotEndThePayment() {
        UUID invoice = issued();
        STRIPE.breaksAfterTheNextRequest();
        assertThatExceptionOfType(StripeUnavailableException.class).isThrownBy(() -> saga.start(invoice));
        UUID payment = steps.openPaymentOf(invoice).orElseThrow().id();
        gateway.close("cs_test_1");

        tell("evt_1", EXPIRED, "cs_test_1");
        assertThat(saga.start(invoice))
                .isEqualTo(new PaymentPageResponse(payment, "https://checkout.example/cs_test_2"));
        tell("evt_2", EXPIRED, "cs_test_1");
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);

        STRIPE.pay("cs_test_2");
        tell("evt_3", COMPLETED, "cs_test_2");
        assertPaid(invoice, payment);
    }

    /** Otherwise the patient could have two pages for one payment, and pay on both. */
    @Test
    void onlyThePageThatIsSavedIsShown() {
        UUID invoice = issued();
        PaymentState payment = steps.begin(invoice);
        String url = "https://checkout.example/of-another-click";
        CheckoutSession quicker = new CheckoutSession(
                "cs_other", url, CheckoutSession.State.OPEN, payment.amount(), null);
        STRIPE.beforeTheNextAnswer(() -> steps.opened(payment.id(), quicker));

        assertThat(saga.start(invoice)).isEqualTo(new PaymentPageResponse(payment.id(), url));
    }

    @Test
    void aPaymentThatEndedMeanwhileShowsNoPage() {
        UUID invoice = issued();
        UUID payment = steps.begin(invoice).id();
        STRIPE.beforeTheNextAnswer(() -> steps.refused(payment, PaymentStatus.STARTED));

        assertThatExceptionOfType(StatusConflictException.class)
                .isThrownBy(() -> saga.start(invoice))
                .withMessageContaining("try again");
    }

    @Test
    void whenStripeRefusesThePatientCanStartAgain(CapturedOutput log) {
        UUID invoice = issued();
        STRIPE.answersOnly(400);
        assertThatExceptionOfType(StripeRefusedException.class).isThrownBy(() -> saga.start(invoice));
        UUID refused = payments.findAll().getFirst().getId();
        assertThat(statusOf(refused)).isEqualTo(PaymentStatus.FAILED);
        assertThat(log.getAll()).contains("Payment " + refused + " needs a person");

        STRIPE.worksAgain();

        assertThat(saga.start(invoice).paymentId()).isNotEqualTo(refused);
    }

    @Test
    void theJobGivesUpWhenStripeRefuses() {
        UUID payment = steps.begin(issued()).id();
        STRIPE.answersOnly(400);

        Gauge failed = meters.get("healthpack.payments.failed").gauge();
        assertThat(failed.value()).isZero();

        passes(Duration.ofMinutes(1));
        job.goOnWithAll();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
        assertThat(failed.value()).isEqualTo(1); // what the alert looks at
    }

    @Test
    void afterADayAskingAgainCouldOpenASecondPageSoAPersonHasToLook() {
        UUID payment = steps.begin(issued()).id();

        passes(Duration.ofHours(24));
        job.goOnWithAll();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
        assertThat(STRIPE.requests()).isEmpty();
    }

    @Test
    void afterFiveTriesInAnHourAPersonHasToLook(CapturedOutput log) {
        UUID invoice = issued();
        UUID payment = steps.begin(invoice).id();
        STRIPE.answersOnly(500);

        for (int minutes : List.of(1, 1, 5, 15)) {
            passes(Duration.ofMinutes(minutes));
            job.goOnWithAll();
            job.goOnWithAll(); // too early for the next try
        }
        assertThat(STRIPE.requests()).hasSize(4);
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.STARTED);
        assertThat(log.getAll()).doesNotContain("needs a person");

        passes(Duration.ofMinutes(40));
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
        assertThat(log.getAll()).contains("ERROR").contains("Payment " + payment + " needs a person");

        passes(Duration.ofDays(1));
        job.goOnWithAll();
        assertThat(STRIPE.requests()).as("nobody asks any more").hasSize(5);
    }

    @Test
    void oneBrokenPaymentDoesNotStopTheOthers() {
        UUID broken = steps.begin(issued()).id();
        UUID healthy = steps.begin(issued()).id();
        STRIPE.answersOnly(500);
        passes(Duration.ofMinutes(1));
        saga.goOn(broken);
        STRIPE.worksAgain();

        job.goOnWithAll();

        assertThat(statusOf(broken)).isEqualTo(PaymentStatus.STARTED);
        assertThat(statusOf(healthy)).isEqualTo(PaymentStatus.WAITING);
    }

    /** Our own mistake, not Stripe's: here a page without a currency, which can't be read. */
    @Test
    void anErrorOfOursCountsAsATryToo(CapturedOutput log) {
        UUID payment = saga.start(issued()).paymentId();
        STRIPE.change("cs_test_1", "currency", null);

        for (int minutes : List.of(30, 1, 5, 15, 40)) {
            passes(Duration.ofMinutes(minutes));
            job.goOnWithAll();
        }

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
        assertThat(log.getAll()).contains("Payment " + payment + " could not be continued");
    }

    // ── Nobody pays, or the event never comes ────────────────────────────────

    @Test
    void aPageIsClosedAfterHalfAnHour() {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();

        passes(Duration.ofMinutes(29));
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);

        passes(Duration.ofMinutes(1));
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(STRIPE.of("cs_test_1", "status")).isEqualTo("expired");
        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.ISSUED);

        assertThat(saga.start(invoice).paymentId()).isNotEqualTo(payment);
    }

    @Test
    void aPaymentCountsAlsoWhenItsEventNeverComes() {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.pay("cs_test_1");

        passes(Duration.ofMinutes(30));
        job.goOnWithAll();

        assertPaid(invoice, payment);
    }

    @Test
    void aPageThatStaysUnclearNeedsAPerson() {
        UUID payment = saga.start(issued()).paymentId();
        STRIPE.change("cs_test_1", "status", "complete");

        for (int minutes : List.of(30, 1, 5, 15, 40)) {
            assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);
            passes(Duration.ofMinutes(minutes));
            job.goOnWithAll();
        }

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
    }

    // ── Events twice, at once, and in the wrong order ────────────────────────

    @Test
    void theSameEventTwiceCountsOnce() {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.pay("cs_test_1");

        tell("evt_1", COMPLETED, "cs_test_1");
        tell("evt_1", COMPLETED, "cs_test_1");
        passes(Duration.ofDays(1000));
        tell("evt_1", COMPLETED, "cs_test_1");

        assertPaid(invoice, payment);
        assertThat(jdbc.sql("SELECT id FROM stripe_event").query(String.class).list())
                .containsExactly("evt_1");
    }

    @RepeatedTest(5)
    void theSameEventTwiceAtOnceCountsOnce() throws Exception {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.pay("cs_test_1");
        StripeEvent event = event("evt_1", COMPLETED, "cs_test_1");

        assertThat(atOnce(() -> take(event), () -> take(event))).containsOnlyNulls();

        assertPaid(invoice, payment);
    }

    @RepeatedTest(5)
    void twoEventsAboutTheSameMoneyAtOnceCountOnce() throws Exception {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.pay("cs_test_1");
        StripeEvent one = event("evt_1", COMPLETED, "cs_test_1");
        StripeEvent other = event("evt_2", "checkout.session.async_payment_succeeded", "cs_test_1");

        assertThat(atOnce(() -> take(one), () -> take(other))).containsOnlyNulls();

        assertPaid(invoice, payment);
        assertThat(STRIPE.refunds()).isZero();
    }

    @Test
    void anEventCanComeBeforeStripesAnswerIsSaved() {
        UUID invoice = issued();
        UUID payment = steps.begin(invoice).id();
        CheckoutSession late = ask(payment);
        STRIPE.pay(late.id());

        tell("evt_1", COMPLETED, late.id());
        steps.opened(payment, late);

        assertPaid(invoice, payment);
        assertThat(payment(payment).getSessionId()).isEqualTo(late.id());
    }

    @Test
    void thePageCanRunOutBeforeStripesAnswerIsSaved() {
        UUID payment = steps.begin(issued()).id();
        CheckoutSession late = ask(payment);
        gateway.close(late.id());

        tell("evt_1", EXPIRED, late.id());
        steps.opened(payment, late);

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.EXPIRED);
    }

    /** In real life a page is either paid or runs out. Whatever Stripe says, money that arrived is never forgotten. */
    @ParameterizedTest
    @CsvSource({"true", "false"})
    void theOrderOfTheEventsDoesNotMatter(boolean paidFirst) {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        gateway.close("cs_test_1");
        StripeEvent expired = event("evt_1", EXPIRED, "cs_test_1");
        STRIPE.change("cs_test_1", "status", "open");
        STRIPE.pay("cs_test_1");
        StripeEvent completed = event("evt_2", COMPLETED, "cs_test_1");

        (paidFirst ? List.of(completed, expired) : List.of(expired, completed)).forEach(saga::take);

        assertPaid(invoice, payment);
    }

    @Test
    void anEventWithoutMoneyIsNoPayment() {
        UUID payment = saga.start(issued()).paymentId();
        STRIPE.change("cs_test_1", "status", "complete");

        tell("evt_1", COMPLETED, "cs_test_1");

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);
        assertThat(facts()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "something-else", "22222222-2222-4222-8222-222222222222"})
    void aPageOfSomebodyElseIsPassedOver(String reference) {
        UUID payment = saga.start(issued()).paymentId();
        STRIPE.pay("cs_test_1");
        STRIPE.change("cs_test_1", "client_reference_id", reference.isEmpty() ? null : reference);

        tell("evt_1", COMPLETED, "cs_test_1");

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);
    }

    // ── The money arrived, but the invoice can't take it ─────────────────────

    @ParameterizedTest
    @CsvSource({"amount_total, 6499", "amount_total, 6501", "currency, usd"})
    void anotherSumThanTheInvoiceSaysGoesBack(String field, String value) {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.pay("cs_test_1");
        STRIPE.change("cs_test_1", field, field.equals("currency") ? value : Long.valueOf(value));

        tell("evt_1", COMPLETED, "cs_test_1");
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.REFUNDING);
        job.goOnWithAll();

        assertRefunded(payment);
        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.ISSUED);
    }

    /** The first payment got lost, so the patient could start a second one. Then both pages were paid. */
    @RepeatedTest(5)
    void anInvoiceIsPaidOnceAndTheOtherMoneyGoesBack() throws Exception {
        UUID invoice = issued();
        UUID first = givenUpButStillOpenAtStripe(invoice);
        UUID second = saga.start(invoice).paymentId();
        STRIPE.pages().forEach(STRIPE::pay);
        StripeEvent one = event("evt_1", COMPLETED, "cs_test_1");
        StripeEvent other = event("evt_2", COMPLETED, "cs_test_2");

        assertThat(atOnce(() -> take(one), () -> take(other))).containsOnlyNulls();
        assertThat(List.of(statusOf(first), statusOf(second)))
                .containsExactlyInAnyOrder(PaymentStatus.PAID, PaymentStatus.REFUNDING);
        job.goOnWithAll();

        assertThat(List.of(statusOf(first), statusOf(second)))
                .containsExactlyInAnyOrder(PaymentStatus.PAID, PaymentStatus.REFUNDED);
        assertThat(STRIPE.refunds()).isEqualTo(1);
        assertThat(facts()).containsExactly("invoice.paid");
        assertThat(commands()).containsExactly("receipt", "payment-received");
    }

    @Test
    void moneyForAVoidInvoiceGoesBack() {
        UUID invoice = issued();
        UUID payment = givenUpButStillOpenAtStripe(invoice);
        invoiceService.markVoid(invoice, "a mistake");
        STRIPE.pay("cs_test_1");

        tell("evt_1", COMPLETED, "cs_test_1");
        job.goOnWithAll();

        assertRefunded(payment, "invoice.voided");
        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.VOID);
    }

    @Test
    void moneyGoesBackWhileAnInsurerMayStillPay() {
        UUID invoice = issued();
        UUID payment = givenUpButStillOpenAtStripe(invoice);
        claims.submit(invoice, new SubmitClaimRequest("Invented Insurance", "M-1"));
        STRIPE.pay("cs_test_1");

        tell("evt_1", COMPLETED, "cs_test_1");
        job.goOnWithAll();

        assertRefunded(payment, "claim.submitted");
        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.ISSUED);
    }

    @Test
    void moneyForAPaymentThatWeHadGivenUpStillPaysTheInvoice() {
        UUID invoice = issued();
        UUID payment = givenUpButStillOpenAtStripe(invoice);
        STRIPE.pay("cs_test_1");

        tell("evt_1", COMPLETED, "cs_test_1");

        assertPaid(invoice, payment);
    }

    @Test
    void aCrashAfterTheRefundSendsTheMoneyBackOnlyOnce() {
        UUID payment = moneyThatHasToGoBack();
        gateway.refund(steps.find(payment).key(), "pi_cs_test_1");
        STRIPE.forgetsTheKeys();

        job.goOnWithAll();
        job.goOnWithAll();

        assertRefunded(payment);
    }

    @Test
    void aRefundWaitsUntilStripeAnswers() {
        UUID payment = moneyThatHasToGoBack();
        STRIPE.answersOnly(500);
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.REFUNDING);

        STRIPE.worksAgain();
        passes(Duration.ofMinutes(1));
        job.goOnWithAll();

        assertRefunded(payment);
    }

    /** Stripe is asked twice for each try: is there a refund already? And then for ours. Only that one has a key. */
    @Test
    void aRefundThatStripeCouldNotMakeIsAskedForWithANewKey() {
        UUID payment = moneyThatHasToGoBack();
        STRIPE.beforeTheNextAnswer(() -> STRIPE.answersOnly(500));
        job.goOnWithAll();
        assertThat(STRIPE.refunds()).isZero();

        STRIPE.worksAgain();
        passes(Duration.ofMinutes(1));
        job.goOnWithAll();

        assertRefunded(payment);
    }

    /** The money is on its way, although Stripe said that something went wrong. */
    @Test
    void aRefundThatStripeMadeInSpiteOfItsErrorIsNotMadeAgain() {
        UUID payment = moneyThatHasToGoBack();
        STRIPE.breaksAfterTheNextRequest();
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.REFUNDING);

        passes(Duration.ofMinutes(1));
        job.goOnWithAll();

        assertRefunded(payment);
    }

    /** We looked, there was no refund yet, and then there was one. Stripe refuses ours, and the next look finds it. */
    @Test
    void moneyThatWentBackInThatMomentDoesNotGoBackTwice() {
        UUID payment = moneyThatHasToGoBack();
        STRIPE.somebodyRefundsWhileWeLook();
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.REFUNDING);

        passes(Duration.ofMinutes(1));
        job.goOnWithAll();

        assertRefunded(payment);
    }

    @Test
    void aRefundCanTakeItsTime() {
        UUID payment = moneyThatHasToGoBack();
        STRIPE.refundsAre("pending");
        job.goOnWithAll();
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.REFUNDING);

        STRIPE.refundsAre("succeeded");
        passes(Duration.ofMinutes(1));
        job.goOnWithAll();

        assertRefunded(payment);
    }

    @Test
    void aRefundThatFailedNeedsAPerson(CapturedOutput log) {
        UUID payment = moneyThatHasToGoBack();
        STRIPE.refundsAre("failed");

        job.goOnWithAll();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
        assertThat(log.getAll())
                .contains("Payment " + payment + " needs a person")
                .contains("has to go back");
    }

    @Test
    void whatComesLateChangesNothingAnyMore() {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.pay("cs_test_1");
        tell("evt_1", COMPLETED, "cs_test_1");

        steps.missed(payment, PaymentStatus.WAITING);
        steps.refused(payment, PaymentStatus.WAITING);
        steps.refunded(payment, RefundState.DONE);
        saga.goOn(payment);

        assertPaid(invoice, payment);
    }

    // ── An administrator makes the invoice void ──────────────────────────────

    @Test
    void aVoidFirstClosesThePage() {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();

        invoiceService.markVoid(invoice, "a mistake");

        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.VOID);
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(STRIPE.pay("cs_test_1")).isFalse();
    }

    @Test
    void aVoidAlsoClosesAPageThatWeOnlyMayHaveOpened() {
        UUID invoice = issued();
        UUID payment = steps.begin(invoice).id();
        CheckoutSession lost = ask(payment);

        invoiceService.markVoid(invoice, "a mistake");

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(STRIPE.pages()).containsExactly(lost.id());
        assertThat(STRIPE.pay(lost.id())).isFalse();
    }

    @Test
    void aVoidIsPossibleAfterAnErrorOfStripe() {
        UUID invoice = issued();
        STRIPE.answersOnly(500);
        assertThatExceptionOfType(StripeUnavailableException.class).isThrownBy(() -> saga.start(invoice));
        STRIPE.worksAgain();

        invoiceService.markVoid(invoice, "a mistake");

        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.VOID);
        assertThat(STRIPE.pay("cs_test_1")).as("the page is closed").isFalse();
    }

    @Test
    void aVoidIsRefusedWhenSomebodyPaidInThatMoment() {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.somebodyPaysWhileWeClose();

        assertThatExceptionOfType(StatusConflictException.class)
                .isThrownBy(() -> invoiceService.markVoid(invoice, "a mistake"))
                .withMessageContaining("PAID");

        assertPaid(invoice, payment);
    }

    @Test
    void aVoidIsRefusedWhileNobodyKnowsWhetherThePatientPaid() {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.answersOnly(500);
        assertThatExceptionOfType(StripeUnavailableException.class)
                .isThrownBy(() -> invoiceService.markVoid(invoice, "a mistake"));

        STRIPE.worksAgain();
        STRIPE.change("cs_test_1", "status", "complete");
        assertThatExceptionOfType(StatusConflictException.class)
                .isThrownBy(() -> invoiceService.markVoid(invoice, "a mistake"))
                .withMessageContaining("right now");

        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.ISSUED);
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.WAITING);
    }

    @Test
    void aPageThatStripeDoesNotKnowDoesNotStopAVoid() {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();
        STRIPE.answersOnly(404);

        invoiceService.markVoid(invoice, "a mistake");

        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.VOID);
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
    }

    /** Whoever wins, the invoice and the money agree, and no money has to go back. */
    @RepeatedTest(10)
    void aVoidAndAPaymentAtTheSameMoment() throws Exception {
        UUID invoice = issued();
        UUID payment = saga.start(invoice).paymentId();

        List<Object> results = atOnce(
                () -> {
                    if (STRIPE.pay("cs_test_1")) {
                        tell("evt_1", COMPLETED, "cs_test_1");
                    }
                    return null;
                },
                () -> invoiceService.markVoid(invoice, "a mistake"));

        assertThat(results.getFirst()).isNull();
        if (results.getLast() instanceof StatusConflictException) {
            assertPaid(invoice, payment);
        } else {
            assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.VOID);
            assertThat(statusOf(payment)).isEqualTo(PaymentStatus.EXPIRED);
        }
        assertThat(STRIPE.refunds()).isZero();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private void assertPaid(UUID invoice, UUID payment) {
        assertThat(statusOfInvoice(invoice)).isEqualTo(InvoiceStatus.PAID);
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.PAID);
        assertThat(facts()).containsExactly("invoice.paid");
        assertThat(commands()).containsExactly("receipt", "payment-received");
    }

    /** @param facts what was published besides. That the invoice was paid is never among it */
    private void assertRefunded(UUID payment, String... facts) {
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(STRIPE.refunds()).isEqualTo(1);
        assertThat(facts()).containsExactly(facts);
        assertThat(commands()).isEmpty();
    }

    private void pay(UUID invoice) {
        String page = "cs_test_" + (STRIPE.pages().size() + 1);
        saga.start(invoice);
        STRIPE.pay(page);
        tell("evt_" + page, COMPLETED, page);
    }

    private UUID moneyThatHasToGoBack() {
        UUID payment = saga.start(issued()).paymentId();
        STRIPE.pay("cs_test_1");
        STRIPE.change("cs_test_1", "amount_total", 1L);
        tell("evt_1", COMPLETED, "cs_test_1");
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.REFUNDING);
        return payment;
    }

    /** Stripe didn't answer for an hour, but the patient still has the page in their browser. */
    private UUID givenUpButStillOpenAtStripe(UUID invoice) {
        UUID payment = saga.start(invoice).paymentId();
        steps.refused(payment, PaymentStatus.WAITING);
        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
        return payment;
    }

    /** Asks Stripe for the page without saving the answer. */
    private CheckoutSession ask(UUID payment) {
        PaymentState state = steps.find(payment);
        return gateway.open(state.key(), payment, state.invoiceId(), state.invoiceNumber(), state.amount());
    }

    private void tell(String id, String type, String page) {
        saga.take(event(id, type, page));
    }

    private Object take(StripeEvent event) {
        saga.take(event);
        return null;
    }

    private StripeEvent event(String id, String type, String page) {
        String body = STRIPE.event(id, type, page);
        return reader.read(body.getBytes(StandardCharsets.UTF_8), signatureOf(body))
                .orElseThrow();
    }
}
