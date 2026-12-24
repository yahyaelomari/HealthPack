package com.yahyaelomari.healthpack.document.domain;

import java.util.Objects;

/** One thing that costs money, on an invoice and on its receipt. */
public record InvoiceLine(String description, int quantity, long unitCents, long totalCents) {

    public InvoiceLine {
        Objects.requireNonNull(description, "description is required");
    }
}
