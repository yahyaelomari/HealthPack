package com.yahyaelomari.healthpack.billing.event;

import com.yahyaelomari.healthpack.billing.domain.Claim;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what happened to an invoice. Call it in the transaction that saves the
 * change. {@code events/invoices.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class InvoiceFacts {

    static final String TOPIC = "healthpack.invoices";

    private final EventOutbox outbox;

    public void issued(Invoice invoice) {
        publish("invoice.issued", invoice);
    }

    /** Also for a draft, which was never issued. */
    public void voided(Invoice invoice) {
        publish("invoice.voided", invoice);
    }

    /** By the patient, or by insurers alone. */
    public void paid(Invoice invoice) {
        publish("invoice.paid", invoice);
    }

    public void claimSubmitted(Invoice invoice, Claim claim) {
        publish("claim.submitted", invoice, claim);
    }

    public void claimAnswered(Invoice invoice, Claim claim) {
        publish("claim.answered", invoice, claim);
    }

    private void publish(String type, Invoice invoice) {
        outbox.add(TOPIC, type, invoice.getId(), new Data(invoice.getPatientId(), invoice.getEncounterId()));
    }

    /** About the invoice too, so that everything that happened to it stays in order. */
    private void publish(String type, Invoice invoice, Claim claim) {
        outbox.add(
                TOPIC,
                type,
                invoice.getId(),
                new ClaimData(invoice.getPatientId(), invoice.getEncounterId(), claim.getId()));
    }

    /** No amounts and no reasons: a fact is kept forever, and every service can read it. */
    private record Data(UUID patientId, UUID encounterId) {}

    private record ClaimData(UUID patientId, UUID encounterId, UUID claimId) {}
}
