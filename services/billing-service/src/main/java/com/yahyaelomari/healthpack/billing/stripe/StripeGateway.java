package com.yahyaelomari.healthpack.billing.stripe;

import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.exception.PaymentsNotSetUpException;
import com.yahyaelomari.healthpack.billing.exception.StripeRefusedException;
import com.yahyaelomari.healthpack.billing.exception.StripeUnavailableException;
import java.util.UUID;

/**
 * All that this service asks of Stripe. An answer can take seconds, so no database transaction is open during a call.
 *
 * <p>Every method throws {@link StripeUnavailableException} when it isn't known whether Stripe did what we asked, so
 * asking again makes sense, and {@link StripeRefusedException} when Stripe said no.
 */
public interface StripeGateway {

    /** @throws PaymentsNotSetUpException without a key for Stripe */
    void requireSetUp();

    /**
     * Opens a page where the patient pays. Asked again within a day, Stripe gives the same page and opens no second one.
     *
     * @param invoiceId only for the address of the invoice in our web app, where the patient comes back to
     * @param invoiceNumber what the patient reads on Stripe's page. Stripe learns nothing about the visit
     */
    CheckoutSession open(UUID paymentId, UUID invoiceId, String invoiceNumber, Money amount);

    /** Closes the page, so that nobody can pay any more, and tells what became of it. Somebody may have been quicker. */
    CheckoutSession close(String sessionId);

    /** Sends all the money back, but never twice. */
    RefundState refund(UUID paymentId, String paymentIntentId);
}
