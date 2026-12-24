package com.yahyaelomari.healthpack.document.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;

/**
 * The proof that a patient paid an invoice.
 *
 * @param number the invoice's
 * @param issuedOn the invoice's
 * @param coveredCents what an insurer paid of the total
 * @param paidCents what the patient paid
 * @param timeZone the clinic's, to show the time of the payment in
 */
public record Receipt(
        String number,
        LocalDate issuedOn,
        Instant paidAt,
        String currency,
        List<InvoiceLine> lines,
        long totalCents,
        long coveredCents,
        long paidCents,
        ZoneId timeZone)
        implements DocumentContent {

    public Receipt {
        Objects.requireNonNull(number, "number is required");
        Objects.requireNonNull(issuedOn, "issuedOn is required");
        Objects.requireNonNull(paidAt, "paidAt is required");
        Money.requireKnown(currency);
        lines = List.copyOf(Objects.requireNonNull(lines, "lines are required"));
        Objects.requireNonNull(timeZone, "timeZone is required");
    }

    public ZonedDateTime paid() {
        return paidAt.atZone(timeZone);
    }

    /** For the template. */
    public String money(long cents) {
        return Money.inWords(cents, currency);
    }
}
