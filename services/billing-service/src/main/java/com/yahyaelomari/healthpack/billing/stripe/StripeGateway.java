package com.yahyaelomari.healthpack.billing.stripe;

import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.exception.PaymentsNotSetUpException;
import com.yahyaelomari.healthpack.billing.exception.StripeFailedException;
import com.yahyaelomari.healthpack.billing.exception.StripeRefusedException;
import com.yahyaelomari.healthpack.billing.exception.StripeUnavailableException;
import java.util.UUID;

/**
 * All that this service asks of Stripe. An answer can take seconds, so no database transaction is open during a call.
 *
 * <p>Every method throws {@link StripeUnavailableException} when it isn't known whether Stripe did what we asked, so
 * asking again makes sense, and {@link StripeRefusedException} when Stripe said no. After a
 * {@link StripeFailedException} asking again only makes sense with another key.
 */
public interface StripeGateway {

    /** @throws PaymentsNotSetUpException without a key for Stripe */
    void requireSetUp();

    /**
     * Opens a page where the patient pays. Asked again within a day with the same key, Stripe gives the same page and
     * opens no second one.
     *
     * @param paymentId comes back in every event about the page
     * @param invoiceId only for the address of the invoice in our web app, where the patient comes back to
     * @param invoiceNumber what the patient reads on Stripe's page. Stripe learns nothing about the visit
     */
    CheckoutSession open(String key, UUID paymentId, UUID invoiceId, String invoiceNumber, Money amount);

    /** Closes the page, so that nobody can pay any more, and tells what became of it. Somebody may have been quicker. */
    CheckoutSession close(String sessionId);

    /** Sends all the money back, but never twice, whatever the key. */
    RefundState refund(String key, String paymentIntentId);
}
