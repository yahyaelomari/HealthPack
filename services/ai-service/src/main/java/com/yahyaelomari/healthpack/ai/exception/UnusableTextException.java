package com.yahyaelomari.healthpack.ai.exception;

/** Voyage can't turn this text into a vector, now or later. */
public class UnusableTextException extends RuntimeException {

    /** @param problem for the log, so without anything of the text */
    public UnusableTextException(String problem) {
        super(problem);
    }
}
