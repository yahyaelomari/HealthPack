package com.yahyaelomari.healthpack.billing.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Stripe gave no answer, so nobody knows yet whether it did what we asked. */
public class StripeUnavailableException extends ProblemException {

    public StripeUnavailableException(Throwable cause) {
        this("Stripe, which handles our payments, isn't answering. Please try again in a few minutes", cause);
    }

    protected StripeUnavailableException(String detail, Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, detail, cause);
    }
}
