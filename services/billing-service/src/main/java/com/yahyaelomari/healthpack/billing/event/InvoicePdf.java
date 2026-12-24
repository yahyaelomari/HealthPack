package com.yahyaelomari.healthpack.billing.event;

import com.yahyaelomari.healthpack.billing.config.BillingProperties;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.InvoiceLine;
import com.yahyaelomari.healthpack.common.outbox.Outbox;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Has document-service make the invoice as a PDF. Like {@link PaymentMessages} it goes through the outbox, so call it in
 * the transaction that issues the invoice.
 */
@Component
@RequiredArgsConstructor
public class InvoicePdf {

    private final Outbox outbox;
    private final BillingProperties settings;

    public void request(Invoice invoice) {
        Content content = new Content(
                invoice.getNumber(),
                invoice.getIssuedOn(),
                invoice.getDueOn(),
                invoice.getCurrency(),
                invoice.getLines().stream().map(InvoicePdf::lineOf).toList(),
                invoice.getTotal().cents(),
                settings.zone().getId());
        outbox.add(
                PaymentMessages.DOCUMENTS,
                "invoice",
                new RenderInvoice("invoice:" + invoice.getId(), "INVOICE", invoice.getPatientId(), content));
    }

    private static Line lineOf(InvoiceLine line) {
        return new Line(
                line.getDescription(),
                line.getQuantity(),
                line.getUnitPrice().cents(),
                line.getTotal().cents());
    }

    /** As in healthpack-proto, {@code messages/pdf-render-invoice.json}, which document-service reads in its test too. */
    private record RenderInvoice(String idempotencyKey, String type, UUID patientId, Content content) {}

    /** @param timeZone the clinic's, to show in when the document was made */
    private record Content(
            String number,
            LocalDate issuedOn,
            LocalDate dueOn,
            String currency,
            List<Line> lines,
            long totalCents,
            String timeZone) {}

    private record Line(String description, int quantity, long unitCents, long totalCents) {}
}
