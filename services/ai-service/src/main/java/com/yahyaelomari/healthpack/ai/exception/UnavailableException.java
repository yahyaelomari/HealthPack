package com.yahyaelomari.healthpack.ai.exception;

/** Something that is needed here is down, too slow or not set up. It can work later. */
public class UnavailableException extends RuntimeException {

    /** @param problem for the log, so without anything that a patient wrote or a document says */
    public UnavailableException(String problem) {
        super(problem);
    }

    /** @param cause never an error of Claude or Voyage, because its text can quote what we sent */
    public UnavailableException(String problem, Throwable cause) {
        super(problem, cause);
    }
}
