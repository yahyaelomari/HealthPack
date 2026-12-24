package com.yahyaelomari.healthpack.audit.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

public class NeverVerifiedException extends ProblemException {

    public NeverVerifiedException() {
        super(HttpStatus.NOT_FOUND, "The audit log has not been checked yet");
    }
}
