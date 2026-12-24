package com.yahyaelomari.healthpack.billing.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public class ClaimNotFoundException extends ProblemException {

    public ClaimNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Claim " + id + " not found");
    }
}
