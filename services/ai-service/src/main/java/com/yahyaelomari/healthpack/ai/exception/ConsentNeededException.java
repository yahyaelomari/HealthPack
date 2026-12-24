package com.yahyaelomari.healthpack.ai.exception;

import java.util.UUID;

/** The patient doesn't allow the assistant, or took it back while the answer was written. */
public class ConsentNeededException extends RuntimeException {

    public ConsentNeededException(UUID patientId) {
        super("Patient " + patientId + " doesn't allow the assistant");
    }
}
