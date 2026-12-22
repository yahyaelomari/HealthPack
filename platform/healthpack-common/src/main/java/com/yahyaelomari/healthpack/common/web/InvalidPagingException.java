package com.yahyaelomari.healthpack.common.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** A page, size or sort parameter that {@link StrictPaging} refused: always 400. */
public class InvalidPagingException extends ErrorResponseException {

    public InvalidPagingException(String detail) {
        super(HttpStatus.BAD_REQUEST, ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail), null);
    }
}
