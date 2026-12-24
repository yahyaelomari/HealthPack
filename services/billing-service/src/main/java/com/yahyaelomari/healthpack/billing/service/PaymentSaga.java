package com.yahyaelomari.healthpack.billing.service;

import com.yahyaelomari.healthpack.billing.api.dto.PaymentPageResponse;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.exception.StripeRefusedException;
import com.yahyaelomari.healthpack.billing.exception.StripeUnavailableException;
import com.yahyaelomari.healthpack.billing.stripe.CheckoutSession;
import com.yahyaelomari.healthpack.billing.stripe.RefundState;
import com.yahyaelomari.healthpack.billing.stripe.StripeEvent;
import com.yahyaelomari.healthpack.billing.stripe.StripeGateway;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Pays an invoice over two systems that share no transaction, ours and Stripe. Each step is saved before the next one
 * begins, and none keeps a transaction open while Stripe thinks. So after a crash at any point the row in the table
 * {@code payment} says what is missing, and {@link PaymentCheck} calls {@link #goOn}.
 *
 * <p>The step that can be undone is the payment, with a refund. See docs/adr/0018-payment-saga.md.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentSaga {

    /** Stripe remembers for at least a day that it was asked. After that, asking again could open a second page. */
    private static final Duration SAFE_TO_ASK_AGAIN = Duration.ofHours(23);

    private final PaymentSteps steps;
    private final StripeGateway stripe;
    private final Clock clock;

    /** @return where the patient pays. A second click gets the same page */
    public PaymentPageResponse start(UUID invoiceId) {
        stripe.requireSetUp();
        PaymentState payment = steps.begin(invoiceId);
        if (payment.status() == PaymentStatus.WAITING) {
            return new PaymentPageResponse(payment.id(), payment.pageUrl());
        }
        try {
            return new PaymentPageResponse(payment.id(), open(payment).url());
        } catch (StripeRefusedException e) {
            steps.refused(payment.id(), payment.status());
            throw e;
        }
    }

    /** Something happened at Stripe. It gets its answer at once: if money has to go back, the job sends it. */
    public void take(StripeEvent event) {
        steps.take(event);
    }

    /**
     * Closes the page of a payment that is open, so that nobody can pay the invoice any more. If somebody just did, the
     * invoice is paid afterwards.
     */
    public void closeOpenPaymentOf(UUID invoiceId) {
        steps.openPaymentOf(invoiceId).ifPresent(payment -> {
            try {
                close(payment);
            } catch (StripeRefusedException _) {
                // There is no page, or it can't be found. If money arrives after all, it goes back
                steps.refused(payment.id(), payment.status());
            }
        });
    }

    /** Asks Stripe how it stands with a payment that is stuck, and takes the next step. */
    public void goOn(UUID id) {
        PaymentState payment = steps.find(id);
        try {
            switch (payment.status()) {
                case STARTED -> open(payment);
                case WAITING -> closeAfterItsTime(payment);
                case REFUNDING -> sendBack(payment);
                default -> {
                    // An event has finished it in the meantime
                }
            }
        } catch (StripeUnavailableException _) {
            steps.missed(id, payment.status());
        } catch (StripeRefusedException _) {
            steps.refused(id, payment.status());
        } catch (RuntimeException e) {
            // Our own fault. It counts as a try too, so that a person hears of it and the other payments go on
            log.error("Payment {} could not be continued", id, e);
            steps.missed(id, payment.status());
        }
    }

    private CheckoutSession open(PaymentState payment) {
        if (payment.startedAt().plus(SAFE_TO_ASK_AGAIN).isBefore(clock.instant())) {
            throw new StripeRefusedException(null);
        }
        CheckoutSession page =
                stripe.open(payment.id(), payment.invoiceId(), payment.invoiceNumber(), payment.amount());
        steps.opened(payment.id(), page);
        return page;
    }

    private CheckoutSession close(PaymentState payment) {
        String page = payment.status() == PaymentStatus.STARTED ? open(payment).id() : payment.sessionId();
        CheckoutSession closed = stripe.close(page);
        steps.learn(closed);
        return closed;
    }

    private void closeAfterItsTime(PaymentState payment) {
        CheckoutSession.State state = close(payment).state();
        if (state != CheckoutSession.State.PAID && state != CheckoutSession.State.EXPIRED) {
            steps.missed(payment.id(), payment.status());
        }
    }

    private void sendBack(PaymentState payment) {
        RefundState state = stripe.refund(payment.id(), payment.paymentIntentId());
        steps.refunded(payment.id(), state);
    }
}
