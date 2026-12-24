package com.yahyaelomari.healthpack.billing.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** The price list has nothing with this code. */
public class UnknownPriceException extends ProblemException {

    public UnknownPriceException(String code) {
        super(HttpStatus.BAD_REQUEST, "The price list has no " + code);
    }
}
