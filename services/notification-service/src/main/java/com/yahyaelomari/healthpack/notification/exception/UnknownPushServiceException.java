package com.yahyaelomari.healthpack.notification.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

public class UnknownPushServiceException extends ProblemException {

    public UnknownPushServiceException() {
        super(HttpStatus.BAD_REQUEST, "'endpoint' is not the address of a known push service");
    }
}
