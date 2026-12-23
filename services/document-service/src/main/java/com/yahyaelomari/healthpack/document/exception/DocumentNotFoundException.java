package com.yahyaelomari.healthpack.document.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** It doesn't exist, or it is someone else's. The caller isn't told which. */
public class DocumentNotFoundException extends ProblemException {

    public DocumentNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "No document found with id " + id);
    }
}
