package com.yahyaelomari.healthpack.billing.event;

import com.yahyaelomari.healthpack.billing.config.BillingProperties;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.InvoiceLine;
import com.yahyaelomari.healthpack.billing.domain.Payment;
import com.yahyaelomari.healthpack.common.outbox.Outbox;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * What the patient gets for a payment: a receipt among their documents, and a message. Both leave through the outbox, so
 * call it in the transaction that saves the payment.
 */
@Component
@RequiredArgsConstructor
public class PaymentMessages {

    static final String DOCUMENTS = "pdf.render";
    static final String NOTIFICATIONS = "notify.send";

    private final Outbox outbox;
    private final BillingProperties settings;

    public void paid(Invoice invoice, Payment payment) {
        outbox.add(DOCUMENTS, "receipt", receiptOf(invoice, payment));
        outbox.add(
                NOTIFICATIONS,
                "payment-received",
                new SendNotification(
                        "payment-received:" + payment.getId(),
                        "PATIENT",
                        invoice.getPatientId(),
                        "PAYMENT_RECEIVED",
                        "ROUTINE",
                        Map.of("invoice", invoice.getNumber()),
                        null));
    }

    private RenderReceipt receiptOf(Invoice invoice, Payment payment) {
        return new RenderReceipt(
                "receipt:" + payment.getId(),
                "RECEIPT",
                invoice.getPatientId(),
                new RenderReceipt.Content(
                        invoice.getNumber(),
                        invoice.getIssuedOn(),
                        payment.getPaidAt(),
                        invoice.getCurrency(),
                        invoice.getLines().stream().map(PaymentMessages::lineOf).toList(),
                        invoice.getTotal().cents(),
                        invoice.getCovered().cents(),
                        payment.getAmount().cents(),
                        settings.zone().getId()));
    }

    private static RenderReceipt.Line lineOf(InvoiceLine line) {
        return new RenderReceipt.Line(
                line.getDescription(),
                line.getQuantity(),
                line.getUnitPrice().cents(),
                line.getTotal().cents());
    }
}
