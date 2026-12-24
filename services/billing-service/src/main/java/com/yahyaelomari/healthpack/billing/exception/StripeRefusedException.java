package com.yahyaelomari.healthpack.billing.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Stripe said no. It would say so again, so a person has to find out why. */
public class StripeRefusedException extends ProblemException {

    public StripeRefusedException(Throwable cause) {
        super(HttpStatus.BAD_GATEWAY, "Stripe didn't accept this payment. Please ask the clinic how to pay", cause);
    }
}
