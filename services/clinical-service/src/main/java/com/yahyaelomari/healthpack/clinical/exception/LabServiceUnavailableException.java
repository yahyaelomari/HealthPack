package com.yahyaelomari.healthpack.clinical.exception;

/** lab-service is down or too slow. Trying again later helps. */
public class LabServiceUnavailableException extends RuntimeException {

    public LabServiceUnavailableException(Throwable cause) {
        super("lab-service is not answering", cause);
    }
}
