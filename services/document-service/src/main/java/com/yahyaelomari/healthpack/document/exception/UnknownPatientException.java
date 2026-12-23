package com.yahyaelomari.healthpack.document.exception;

import java.util.UUID;

/** A command names a patient who doesn't exist. */
public class UnknownPatientException extends RuntimeException {

    public UnknownPatientException(UUID patientId) {
        super("No patient found with id " + patientId);
    }
}
