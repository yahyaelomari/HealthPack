package com.yahyaelomari.healthpack.common.terminology;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** terminology-service is down or too slow, so nobody knows whether a code is right. */
public class TerminologyUnavailableException extends ProblemException {

    public TerminologyUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "The terminology service is not available, try again later", cause);
    }
}
