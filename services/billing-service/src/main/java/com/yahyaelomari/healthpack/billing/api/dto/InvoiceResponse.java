package com.yahyaelomari.healthpack.billing.api.dto;

import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.Money;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param number null until it is issued, and so are the two dates
 * @param covered what insurers pay of the total
 * @param amountDue what the patient still has to pay. Nothing, once it is paid or void
 * @param voidReason null unless it is void
 */
public record InvoiceResponse(
        UUID id,
        @Nullable String number,
        UUID encounterId,
        UUID patientId,
        InvoiceStatus status,
        List<InvoiceLineResponse> lines,
        Money total,
        Money covered,
        Money amountDue,
        @Nullable LocalDate issuedOn,
        @Nullable LocalDate dueOn,
        @Nullable String voidReason,
        Instant createdAt) {}
