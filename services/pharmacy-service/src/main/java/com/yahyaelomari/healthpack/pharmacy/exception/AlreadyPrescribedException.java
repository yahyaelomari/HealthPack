package com.yahyaelomari.healthpack.pharmacy.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** The patient already gets the same drug from another prescription. */
public class AlreadyPrescribedException extends ProblemException {

    public AlreadyPrescribedException(UUID activePrescriptionId) {
        super(
                HttpStatus.CONFLICT,
                "The patient already has an active prescription for this drug: " + activePrescriptionId);
    }
}
