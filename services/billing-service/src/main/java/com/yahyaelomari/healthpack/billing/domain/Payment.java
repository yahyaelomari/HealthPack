package com.yahyaelomari.healthpack.billing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One attempt to pay an invoice, and the state of its saga. Whoever changes it holds the invoice's row, so the webhook,
 * the scheduled job and a click never work on the payments of one invoice at the same time.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "payment")
public class Payment {

    /** How long a patient has to pay. */
    private static final Duration WINDOW = Duration.ofMinutes(30);

    /** Longer than a request to Stripe can take, so the job never asks while a request still does. */
    private static final Duration TIME_TO_OPEN = Duration.ofMinutes(1);

    /** Between five tries. Together they are about an hour. */
    private static final List<Duration> PAUSES =
            List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofMinutes(40));

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PaymentStatus status;

    @Getter(AccessLevel.NONE)
    @Column(name = "amount", nullable = false, updatable = false)
    private long cents;

    @Getter(AccessLevel.NONE)
    @Column(name = "currency", nullable = false, updatable = false)
    private String currency;

    /** Stripe's ID of the page. */
    @Column(name = "session_id")
    private String sessionId;

    @Column(name = "page_url")
    private String pageUrl;

    /** Stripe's ID of the money, which a refund needs. */
    @Column(name = "payment_intent_id")
    private String paymentIntentId;

    /** Of the key that Stripe gets. One higher after each error of Stripe's own. */
    @Getter(AccessLevel.NONE)
    @Column(name = "key_number", nullable = false)
    private int keyNumber = 1;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    /** When we learned that the money arrived. */
    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "tries", nullable = false)
    private int tries;

    /** When the job looks at it next. Null when there is nothing left to do. */
    @Column(name = "next_check_at")
    private Instant nextCheckAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    public Payment(UUID invoiceId, Money amount, Instant now) {
        this.invoiceId = invoiceId;
        this.cents = amount.cents();
        this.currency = amount.currency();
        this.startedAt = now;
        moveTo(PaymentStatus.STARTED, now.plus(TIME_TO_OPEN));
    }

    public Money getAmount() {
        return new Money(cents, currency);
    }

    /** What Stripe knows a repeated request by. It's saved before Stripe hears it. */
    public String getStripeKey() {
        return id + "-" + keyNumber;
    }

    /**
     * Stripe had an error of its own, and would repeat it for the same key.
     *
     * @param used the key that it was asked with. If another request changed it already, that was the same error
     */
    public void takeNewKey(String used) {
        if (getStripeKey().equals(used)) {
            keyNumber++;
        }
    }

    /** Stripe has a page for it. Does nothing when an event was quicker than Stripe's answer. */
    public void opened(String sessionId, String pageUrl) {
        if (status == PaymentStatus.STARTED) {
            this.sessionId = sessionId;
            this.pageUrl = pageUrl;
            moveTo(PaymentStatus.WAITING, startedAt.plus(WINDOW));
        }
    }

    /** True from the moment we knew of the money, also when it went back later. */
    public boolean hasMoneyArrived() {
        return paidAt != null;
    }

    /** The invoice is paid with it. */
    public void settle(String sessionId, String paymentIntentId, Instant now) {
        moneyArrived(sessionId, paymentIntentId, now);
        moveTo(PaymentStatus.PAID, null);
    }

    /** The invoice couldn't take it. The job sends it back. */
    public void sendBack(String sessionId, String paymentIntentId, Instant now) {
        moneyArrived(sessionId, paymentIntentId, now);
        moveTo(PaymentStatus.REFUNDING, now);
    }

    /**
     * Stripe closed a page, and nobody had paid.
     *
     * @param page which one. Stripe can have made one although it answered with an error. Nobody ever saw that one, so
     *     its end means nothing
     */
    public void expire(String page) {
        // Before Stripe's answer is saved we don't know the page's name, but with one key there is only one page
        boolean current = sessionId == null ? keyNumber == 1 : sessionId.equals(page);
        if (current && PaymentStatus.OPEN.contains(status)) {
            moveTo(PaymentStatus.EXPIRED, null);
        }
    }

    public void refunded() {
        moveTo(PaymentStatus.REFUNDED, null);
    }

    /** Stripe gave no clear answer. Another try comes later, and after the fifth one a person has to look at it. */
    public void missed(Instant now) {
        tries++;
        if (tries > PAUSES.size()) {
            fail();
        } else {
            nextCheckAt = now.plus(PAUSES.get(tries - 1));
        }
    }

    public void fail() {
        status = PaymentStatus.FAILED;
        nextCheckAt = null;
    }

    private void moneyArrived(String sessionId, String paymentIntentId, Instant now) {
        this.sessionId = sessionId;
        this.paymentIntentId = paymentIntentId;
        this.paidAt = now;
    }

    private void moveTo(PaymentStatus next, Instant nextCheckAt) {
        this.status = next;
        this.tries = 0;
        this.nextCheckAt = nextCheckAt;
    }
}
