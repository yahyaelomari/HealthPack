package com.yahyaelomari.healthpack.billing.exception;

/** There is no key for Stripe. */
public class PaymentsNotSetUpException extends StripeUnavailableException {

    public PaymentsNotSetUpException() {
        super("Paying online isn't possible yet. Please ask the clinic how to pay", null);
    }
}
