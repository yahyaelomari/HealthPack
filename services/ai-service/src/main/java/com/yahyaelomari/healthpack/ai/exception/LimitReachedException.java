package com.yahyaelomari.healthpack.ai.exception;

import java.util.UUID;

/** The patient has asked everything they can ask today. */
public class LimitReachedException extends RuntimeException {

    public LimitReachedException(UUID patientId, int most) {
        super("Patient " + patientId + " has asked " + most + " questions today, and that is the limit");
    }
}
