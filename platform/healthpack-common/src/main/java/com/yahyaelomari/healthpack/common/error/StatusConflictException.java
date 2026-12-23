package com.yahyaelomari.healthpack.common.error;

import org.springframework.http.HttpStatus;

/** The record's status doesn't allow this change, such as cancelling an appointment that already took place. */
public class StatusConflictException extends ProblemException {

    public StatusConflictException(String detail) {
        super(HttpStatus.CONFLICT, detail);
    }
}
