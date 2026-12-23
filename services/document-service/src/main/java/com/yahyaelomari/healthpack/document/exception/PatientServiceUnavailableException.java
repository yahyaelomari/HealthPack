package com.yahyaelomari.healthpack.document.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** patient-service is down or too slow, so the document can't be made right now. */
public class PatientServiceUnavailableException extends ProblemException {

    public PatientServiceUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "The patient could not be looked up, try again later", cause);
    }
}
