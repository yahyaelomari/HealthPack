package com.yahyaelomari.healthpack.identity.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** The patientId to link does not exist in patient-service. */
public class PatientNotFoundException extends ProblemException {

    public PatientNotFoundException(UUID patientId) {
        super(HttpStatus.NOT_FOUND, "No patient found with id " + patientId);
    }
}
