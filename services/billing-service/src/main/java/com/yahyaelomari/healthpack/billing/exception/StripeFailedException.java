package com.yahyaelomari.healthpack.billing.exception;

/**
 * Something went wrong at Stripe itself. Whether it did what we asked isn't known, and it gives this same answer to the
 * same key for a day. So the next try needs a new key.
 */
public class StripeFailedException extends StripeUnavailableException {

    public StripeFailedException(Throwable cause) {
        super(cause);
    }
}
