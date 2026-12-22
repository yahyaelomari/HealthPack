package com.yahyaelomari.healthpack.scheduling.exception;

// patient-service didn't answer in time or is down, so nobody knows whether the
// patient exists. Kept apart from PatientNotFoundException: the caller can retry this one.
public class PatientServiceUnavailableException extends RuntimeException {

    public PatientServiceUnavailableException(Throwable cause) {
        super("The patient service is not available, try again later", cause);
    }
}
