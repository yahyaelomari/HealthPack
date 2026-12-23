package com.yahyaelomari.healthpack.identity.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

public class PatientServiceUnavailableException extends ProblemException {

    public PatientServiceUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "The patient service is not available, try again later", cause);
    }
}
