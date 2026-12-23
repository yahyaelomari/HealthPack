package com.yahyaelomari.healthpack.audit.exception;

/** A message that will never be a fact, so reading it again doesn't help. */
public class UnreadableFactException extends RuntimeException {

    /** The message says what is wrong without quoting the text, which can hold anything. */
    public UnreadableFactException(Exception cause) {
        super("not a fact: " + cause.getClass().getSimpleName(), cause);
    }
}
