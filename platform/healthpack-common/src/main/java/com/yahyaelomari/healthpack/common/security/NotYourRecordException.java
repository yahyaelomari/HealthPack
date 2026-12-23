package com.yahyaelomari.healthpack.common.security;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** A patient asked for a record that isn't theirs. The answer never says whether that record exists. */
public class NotYourRecordException extends ProblemException {

    public NotYourRecordException() {
        super(HttpStatus.FORBIDDEN, "You can only open your own records");
    }
}
