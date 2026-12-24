package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Somebody sends more messages than a person can type. */
public class TooManyMessagesException extends ProblemException {

    public TooManyMessagesException() {
        super(HttpStatus.TOO_MANY_REQUESTS, "You are sending messages very fast. Wait a moment and try again");
    }
}
