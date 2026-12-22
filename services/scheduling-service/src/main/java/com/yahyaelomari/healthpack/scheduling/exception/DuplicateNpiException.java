package com.yahyaelomari.healthpack.scheduling.exception;

/** Thrown when a practitioner is registered with an NPI that uk_practitioner_npi already holds. */
public class DuplicateNpiException extends RuntimeException {

    public DuplicateNpiException(Throwable cause) {
        super("A practitioner with this NPI is already registered", cause);
    }
}
