package com.yahyaelomari.healthpack.bff.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** The caller may see the patient, but not this. */
public class NotForYouException extends ProblemException {

    /** @param what such as "timeline" */
    public NotForYouException(String what) {
        super(HttpStatus.FORBIDDEN, "Your role doesn't include this: " + what);
    }
}
