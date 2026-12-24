package com.yahyaelomari.healthpack.billing.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Counts the invoices of each year, without a gap. */
@Repository
@RequiredArgsConstructor
public class InvoiceNumbers {

    private final JdbcClient jdbc;

    /**
     * Takes the next number, such as 2026-000001. Call it in the transaction that issues the invoice.
     *
     * <p>That transaction holds the year's row until it ends, so a second one waits here and then counts on from what
     * the first one left. When the first one fails, its number was never taken, and the second one gets it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String next(int year) {
        int number = jdbc.sql("""
                        INSERT INTO invoice_counter (year, last_number) VALUES (:year, 1)
                        ON CONFLICT (year) DO UPDATE SET last_number = invoice_counter.last_number + 1
                        RETURNING last_number""").param("year", year).query(Integer.class).single();
        return "%d-%06d".formatted(year, number);
    }
}
