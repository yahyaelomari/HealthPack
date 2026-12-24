package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Redis is down, and without it no ticket can be kept or checked. */
public class TicketsUnavailableException extends ProblemException {

    public TicketsUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "No live connection can be opened at the moment, try again later", cause);
    }
}
