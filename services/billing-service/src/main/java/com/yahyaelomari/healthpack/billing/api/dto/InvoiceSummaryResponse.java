package com.yahyaelomari.healthpack.billing.api.dto;

import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.Money;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An invoice in a list, without its lines.
 *
 * @param number null until it is issued, and so are the two dates
 * @param amountDue what the patient still has to pay. Nothing, once it is paid or void
 */
public record InvoiceSummaryResponse(
        UUID id,
        @Nullable String number,
        UUID encounterId,
        UUID patientId,
        InvoiceStatus status,
        Money total,
        Money amountDue,
        @Nullable LocalDate issuedOn,
        @Nullable LocalDate dueOn,
        Instant createdAt) {}
