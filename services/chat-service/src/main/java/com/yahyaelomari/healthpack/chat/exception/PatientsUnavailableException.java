package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** patient-service is down or too slow, so nobody knows whether the patient exists. */
public class PatientsUnavailableException extends ProblemException {

    public PatientsUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "The patient service is not available, try again later", cause);
    }
}
