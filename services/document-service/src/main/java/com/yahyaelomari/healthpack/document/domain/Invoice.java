package com.yahyaelomari.healthpack.document.domain;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/**
 * What a patient has to pay for a visit, on the day the invoice was issued.
 *
 * @param number the one the patient sees, such as 2026-000001
 * @param timeZone the clinic's, to show in when the document was made
 */
public record Invoice(
        String number,
        LocalDate issuedOn,
        LocalDate dueOn,
        String currency,
        List<InvoiceLine> lines,
        long totalCents,
        ZoneId timeZone)
        implements DocumentContent {

    public Invoice {
        Objects.requireNonNull(number, "number is required");
        Objects.requireNonNull(issuedOn, "issuedOn is required");
        Objects.requireNonNull(dueOn, "dueOn is required");
        Money.requireKnown(currency);
        lines = List.copyOf(Objects.requireNonNull(lines, "lines are required"));
        Objects.requireNonNull(timeZone, "timeZone is required");
    }

    /** For the template. */
    public String money(long cents) {
        return Money.inWords(cents, currency);
    }
}
