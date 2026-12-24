package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** scheduling-service is down or too slow, so nobody knows who treats the patient. */
public class AppointmentsUnavailableException extends ProblemException {

    public AppointmentsUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "The scheduling service is not available, try again later", cause);
    }
}
