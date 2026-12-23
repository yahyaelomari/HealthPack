package com.yahyaelomari.healthpack.identity.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** The login already has a link of this type, or the record already belongs to another login. */
public class AlreadyLinkedException extends ProblemException {

    public AlreadyLinkedException(Throwable cause) {
        super(HttpStatus.CONFLICT, "This login or this record is already linked", cause);
    }
}
