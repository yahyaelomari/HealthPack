package com.yahyaelomari.healthpack.billing.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Nothing proves that this event came from Stripe. */
public class UnprovenEventException extends ProblemException {

    public UnprovenEventException() {
        super(HttpStatus.BAD_REQUEST, "The signature is missing, wrong or too old");
    }
}
