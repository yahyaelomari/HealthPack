package com.yahyaelomari.healthpack.billing.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public class InvoiceNotFoundException extends ProblemException {

    public InvoiceNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Invoice " + id + " not found");
    }
}
