package com.yahyaelomari.healthpack.pharmacy.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/**
 * terminology-service doesn't know one of the drugs, for example because its codes aren't completely loaded. "Nothing
 * found" would then be a false comfort, so this counts like an outage.
 */
public class InteractionsUnknownException extends ProblemException {

    public InteractionsUnknownException() {
        super(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Not every drug of this patient could be checked for interactions, try again later");
    }
}
