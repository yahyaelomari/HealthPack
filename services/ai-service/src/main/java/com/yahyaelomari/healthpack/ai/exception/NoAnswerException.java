package com.yahyaelomari.healthpack.ai.exception;

/** Claude was there, but what it wrote is no complete answer. Nothing of it is kept. */
public class NoAnswerException extends RuntimeException {

    /** @param problem for the log, so without anything of the answer */
    public NoAnswerException(String problem) {
        super(problem);
    }
}
