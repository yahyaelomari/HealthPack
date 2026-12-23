package com.yahyaelomari.healthpack.notification.exception;

/** patient-service is down or too slow, so nobody knows where to send this. Trying again later helps. */
public class PatientServiceUnavailableException extends RuntimeException {

    public PatientServiceUnavailableException(Throwable cause) {
        super("patient-service is not answering", cause);
    }
}
