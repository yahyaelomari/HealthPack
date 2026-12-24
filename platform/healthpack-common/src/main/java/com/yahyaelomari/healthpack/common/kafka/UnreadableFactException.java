package com.yahyaelomari.healthpack.common.kafka;

/** A message that is no fact, or lacks something its reader needs. Reading it again won't help. */
public class UnreadableFactException extends RuntimeException {

    /** @param problem for the log, so without anything from the message itself */
    UnreadableFactException(String problem) {
        super(problem);
    }
}
