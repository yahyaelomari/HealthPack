package com.yahyaelomari.healthpack.bff.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Another service is down or too slow, so its fields stay empty this time. */
public class ServiceUnavailableException extends ProblemException {

    /** @param service such as "lab" */
    public ServiceUnavailableException(String service, Throwable cause) {
        super(
                HttpStatus.SERVICE_UNAVAILABLE,
                "The %s service is not available, try again later".formatted(service),
                cause);
    }
}
