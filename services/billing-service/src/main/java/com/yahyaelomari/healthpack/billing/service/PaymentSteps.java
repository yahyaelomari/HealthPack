package com.yahyaelomari.healthpack.billing.service;

import com.yahyaelomari.healthpack.billing.domain.ClaimStatus;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.Payment;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.event.InvoiceFacts;
import com.yahyaelomari.healthpack.billing.event.PaymentMessages;
import com.yahyaelomari.healthpack.billing.exception.InvoiceNotFoundException;
import com.yahyaelomari.healthpack.billing.repository.ClaimRepository;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.repository.PaymentRepository;
import com.yahyaelomari.healthpack.billing.repository.SeenStripeEvents;
import com.yahyaelomari.healthpack.billing.stripe.CheckoutSession;
import com.yahyaelomari.healthpack.billing.stripe.CheckoutSession.State;
import com.yahyaelomari.healthpack.billing.stripe.RefundState;
import com.yahyaelomari.healthpack.billing.stripe.StripeEvent;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The payment saga's changes to the database. Each method is one transaction and never talks to Stripe;
 * {@link PaymentSaga} does that in between.
 *
 * <p>Each one first holds the invoice's row, so it sees what the one before it left. A step can come twice or too late:
 * it looks at the state it finds, and does nothing when there is nothing left to do.
 */
@Slf4j
@Component
@Transactional
@RequiredArgsConstructor
class PaymentSteps {

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final ClaimRepository claims;
    private final SeenStripeEvents seen;
    private final InvoiceFacts facts;
    private final PaymentMessages messages;
    private final Clock clock;

    /** Starts a payment, or finds the one that is open already. */
    public PaymentState begin(UUID invoiceId) {
        Invoice invoice =
                invoices.findAndHoldById(invoiceId).orElseThrow(() -> new InvoiceNotFoundException(invoiceId));
        Payment payment = payments.findByInvoiceIdAndStatusIn(invoiceId, PaymentStatus.OPEN)
                .orElseGet(() -> payments.saveAndFlush(newPaymentOf(invoice)));
        return PaymentState.of(payment, invoice);
    }

    @Transactional(readOnly = true)
    public Optional<PaymentState> openPaymentOf(UUID invoiceId) {
        return payments.findByInvoiceIdAndStatusIn(invoiceId, PaymentStatus.OPEN)
                .map(this::stateOf);
    }

    @Transactional(readOnly = true)
    public PaymentState find(UUID id) {
        return stateOf(payments.findById(id).orElseThrow());
    }

    /** The payments that are stuck, or that nobody made in time. */
    @Transactional(readOnly = true)
    public List<UUID> due(int limit) {
        return payments.findDue(clock.instant(), Limit.of(limit));
    }

    /** Stripe has a page for it now. */
    public void opened(UUID id, CheckoutSession session) {
        change(id, (_, payment) -> payment.opened(session.id(), session.url()));
    }

    /** The same event a second time changes nothing, not even after years. */
    public void take(StripeEvent event) {
        if (seen.isFirst(event.id(), event.type())) {
            learn(event.session());
        }
    }

    /**
     * Stripe told us how it stands with a payment page: in an event, or because we asked. It is the truth, whatever we
     * thought before. Money can also arrive for a payment that we had given up.
     */
    public void learn(CheckoutSession session) {
        Optional<UUID> id = ourPayment(session);
        if (id.isEmpty()) {
            log.warn("Stripe's page {} doesn't belong to a payment of ours", session.id());
        } else if (session.state() == State.PAID) {
            change(id.get(), (invoice, payment) -> moneyArrived(invoice, payment, session));
        } else if (session.state() == State.EXPIRED) {
            change(id.get(), (_, payment) -> payment.expire());
        }
    }

    public void refunded(UUID id, RefundState state) {
        change(id, (_, payment) -> {
            if (payment.getStatus() != PaymentStatus.REFUNDING) {
                return;
            }
            switch (state) {
                case DONE -> payment.refunded();
                case FAILED -> giveUp(payment);
                case PENDING -> tryLater(payment);
            }
        });
    }

    /** @param asked how it stood when Stripe was asked. If that changed, the answer we miss is about the past */
    public void missed(UUID id, PaymentStatus asked) {
        change(id, (_, payment) -> {
            if (payment.getStatus() == asked) {
                tryLater(payment);
            }
        });
    }

    /** @param asked how it stood when Stripe refused */
    public void refused(UUID id, PaymentStatus asked) {
        change(id, (_, payment) -> {
            if (payment.getStatus() == asked) {
                giveUp(payment);
            }
        });
    }

    private Payment newPaymentOf(Invoice invoice) {
        invoice.requireIssued();
        if (hasOpenClaim(invoice)) {
            throw new StatusConflictException("We are waiting for the insurer's answer about invoice "
                    + invoice.getNumber() + ". It can be paid once we know what is left to pay");
        }
        return new Payment(invoice.getId(), invoice.getAmountDue(), clock.instant());
    }

    private void moneyArrived(Invoice invoice, Payment payment, CheckoutSession session) {
        if (payment.hasMoneyArrived()) {
            return; // another event about the same money
        }
        Instant now = clock.instant();
        if (canTake(invoice, payment, session)) {
            payment.settle(session.id(), session.paymentIntentId(), now);
            invoice.markPaid();
            facts.paid(invoice);
            messages.paid(invoice, payment);
        } else {
            payment.sendBack(session.id(), session.paymentIntentId(), now);
            log.warn("Payment {} goes back: invoice {} can't take it", payment.getId(), invoice.getId());
        }
    }

    /** Not when it is void or paid already, when an insurer may still pay it, or when it isn't exactly the sum it needs. */
    private boolean canTake(Invoice invoice, Payment payment, CheckoutSession session) {
        return invoice.getStatus() == InvoiceStatus.ISSUED
                && !hasOpenClaim(invoice)
                && session.amount().equals(payment.getAmount())
                && session.amount().equals(invoice.getAmountDue());
    }

    private boolean hasOpenClaim(Invoice invoice) {
        return claims.existsByInvoiceIdAndStatus(invoice.getId(), ClaimStatus.OPEN);
    }

    private void tryLater(Payment payment) {
        payment.missed(clock.instant());
        if (payment.getStatus() == PaymentStatus.FAILED) {
            tellAPerson(payment);
        }
    }

    private void giveUp(Payment payment) {
        payment.fail();
        tellAPerson(payment);
    }

    private static void tellAPerson(Payment payment) {
        log.error(
                "Payment {} needs a person: it can't be finished. The money {}",
                payment.getId(),
                payment.hasMoneyArrived() ? "arrived and has to go back" : "may or may not have arrived at Stripe");
    }

    private void change(UUID id, BiConsumer<Invoice, Payment> step) {
        UUID invoiceId = payments.findInvoiceIdOf(id).orElseThrow();
        Invoice invoice = invoices.findAndHoldById(invoiceId).orElseThrow();
        step.accept(invoice, payments.findById(id).orElseThrow());
    }

    /** Stripe's account can have pages that somebody else made, for example another copy of the clinic's system. */
    private Optional<UUID> ourPayment(CheckoutSession session) {
        try {
            return Optional.ofNullable(session.paymentId())
                    .map(UUID::fromString)
                    .filter(payments::existsById);
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    private PaymentState stateOf(Payment payment) {
        return PaymentState.of(
                payment, invoices.findById(payment.getInvoiceId()).orElseThrow());
    }
}
