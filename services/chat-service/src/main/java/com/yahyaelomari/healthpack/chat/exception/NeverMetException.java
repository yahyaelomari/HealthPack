package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** A patient wants to write to somebody who doesn't treat them. */
public class NeverMetException extends ProblemException {

    public NeverMetException() {
        super(HttpStatus.CONFLICT, "You can write to a practitioner once you have an appointment with them");
    }
}
