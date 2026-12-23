package com.yahyaelomari.healthpack.identity.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public class UserLinkNotFoundException extends ProblemException {

    public UserLinkNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "No link found with id " + id);
    }
}
