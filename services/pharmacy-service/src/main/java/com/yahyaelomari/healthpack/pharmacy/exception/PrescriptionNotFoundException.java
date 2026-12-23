package com.yahyaelomari.healthpack.pharmacy.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public class PrescriptionNotFoundException extends ProblemException {

    public PrescriptionNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Prescription " + id + " not found");
    }
}
