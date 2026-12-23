package com.yahyaelomari.healthpack.common.error;

import org.springframework.http.HttpStatus;

/** A well-formed value that can't be true next to what is stored, such as a death before the birth. */
public class ImpossibleValueException extends ProblemException {

    public ImpossibleValueException(String detail) {
        super(HttpStatus.BAD_REQUEST, detail);
    }
}
