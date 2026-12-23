package com.yahyaelomari.healthpack.lab.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public class LabOrderNotFoundException extends ProblemException {

    public LabOrderNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Lab order " + id + " not found");
    }
}
