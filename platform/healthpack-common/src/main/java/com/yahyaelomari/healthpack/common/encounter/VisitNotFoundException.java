package com.yahyaelomari.healthpack.common.encounter;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** clinical-service knows no visit with this ID. */
public class VisitNotFoundException extends ProblemException {

    public VisitNotFoundException(UUID encounterId) {
        super(HttpStatus.NOT_FOUND, "Encounter " + encounterId + " not found");
    }
}
