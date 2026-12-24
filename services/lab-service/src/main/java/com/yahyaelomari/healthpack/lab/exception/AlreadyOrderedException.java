package com.yahyaelomari.healthpack.lab.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** The visit already has an order for this test that waits for its result. */
public class AlreadyOrderedException extends ProblemException {

    public AlreadyOrderedException(String code) {
        super(HttpStatus.CONFLICT, "Test " + code + " is already ordered in this visit and waits for its result");
    }
}
