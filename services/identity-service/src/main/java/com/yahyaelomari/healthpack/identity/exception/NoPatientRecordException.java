package com.yahyaelomari.healthpack.identity.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Nobody linked this login to a patient yet, so there is nobody it could decide for. */
public class NoPatientRecordException extends ProblemException {

    public NoPatientRecordException() {
        super(HttpStatus.FORBIDDEN, "Your login isn't linked to a patient record yet. The clinic can do that for you");
    }
}
