package com.yahyaelomari.healthpack.document.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** scheduling-service is down or too slow, so the document can't be made right now. */
public class SchedulingServiceUnavailableException extends ProblemException {

    public SchedulingServiceUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "The practitioner could not be looked up, try again later", cause);
    }
}
