package com.yahyaelomari.healthpack.common.encounter;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** clinical-service is down or too slow, so nobody knows whether something can be added to a visit. */
public class VisitsUnavailableException extends ProblemException {

    public VisitsUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "The clinical service is not available, try again later", cause);
    }
}
