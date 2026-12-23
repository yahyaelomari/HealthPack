package com.yahyaelomari.healthpack.common.security;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** identity-service is down or too slow, so nobody knows whose record the caller may open. */
public class IdentityUnavailableException extends ProblemException {

    public IdentityUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "The identity service is not available, try again later", cause);
    }
}
