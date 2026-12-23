package com.yahyaelomari.healthpack.billing.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public class InvoiceLineNotFoundException extends ProblemException {

    public InvoiceLineNotFoundException(UUID lineId) {
        super(HttpStatus.NOT_FOUND, "The invoice has no line " + lineId);
    }
}
