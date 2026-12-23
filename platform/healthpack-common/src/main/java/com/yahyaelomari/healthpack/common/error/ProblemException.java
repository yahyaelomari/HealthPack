package com.yahyaelomari.healthpack.common.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * The base of a service's own exceptions: it knows the status and the text the caller gets, so
 * {@link ProblemDetailsAutoConfiguration} turns it into an RFC 9457 answer without one handler
 * method per exception. The detail is shown to the caller: IDs are fine, patient data is not.
 */
public abstract class ProblemException extends ErrorResponseException {

    protected ProblemException(HttpStatus status, String detail) {
        this(status, detail, null);
    }

    protected ProblemException(HttpStatus status, String detail, Throwable cause) {
        super(status, ProblemDetail.forStatusAndDetail(status, detail), cause);
    }

    @Override
    public String getMessage() {
        return getBody().getDetail();
    }
}
