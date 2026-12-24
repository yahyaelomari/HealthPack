package com.yahyaelomari.healthpack.billing.event;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The command that document-service takes from the queue {@code pdf.render}, for a receipt. What both must match is the
 * example in healthpack-proto, {@code messages/pdf-render-receipt.json}.
 */
public record RenderReceipt(String idempotencyKey, String type, UUID patientId, Content content) {

    /**
     * @param coveredCents what an insurer paid of the total
     * @param paidCents what the patient paid
     * @param timeZone the clinic's, to show the time of the payment in
     */
    public record Content(
            String number,
            LocalDate issuedOn,
            Instant paidAt,
            String currency,
            List<Line> lines,
            long totalCents,
            long coveredCents,
            long paidCents,
            String timeZone) {}

    public record Line(String description, int quantity, long unitCents, long totalCents) {}
}
