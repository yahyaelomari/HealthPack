package com.yahyaelomari.healthpack.bff.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** No such patient, or somebody else's record. The answer never says which of the two. */
public class PatientNotFoundException extends ProblemException {

    public static final String DETAIL = "There is no patient with this ID";

    public PatientNotFoundException() {
        super(HttpStatus.NOT_FOUND, DETAIL);
    }
}
