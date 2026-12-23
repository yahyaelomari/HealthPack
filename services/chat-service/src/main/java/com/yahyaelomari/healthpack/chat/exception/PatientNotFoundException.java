package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public class PatientNotFoundException extends ProblemException {

    public PatientNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Patient " + id + " not found");
    }
}
