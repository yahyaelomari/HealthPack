package com.yahyaelomari.healthpack.pharmacy.exception;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** What ProblemDetailsAutoConfiguration in healthpack-common can't know. It answers everything else. */
@RestControllerAdvice
public class PharmacyExceptionHandler {

    /** Two people changed one prescription in the same moment, such as two pharmacists. The first one won. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail handleTwoAtOnce(OptimisticLockingFailureException ex) {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "Someone else changed this prescription in the same moment. Nothing was saved");
    }
}
