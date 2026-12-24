package com.yahyaelomari.healthpack.pharmacy.event;

import com.yahyaelomari.healthpack.common.outbox.Outbox;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Has document-service make the prescription as a PDF. It goes through the outbox, so call it in the transaction that
 * saves the prescription.
 */
@Component
public class PrescriptionPdf {

    static final String QUEUE = "pdf.render";

    private final Outbox outbox;
    private final ZoneId zone;

    /** @param zone the clinic's: it decides which day it was */
    public PrescriptionPdf(Outbox outbox, @Value("${healthpack.pharmacy.zone}") ZoneId zone) {
        this.outbox = outbox;
        this.zone = zone;
    }

    /** Without the reason for a dangerous combination: that is a note between professionals, and the patient gets this. */
    public void request(Prescription prescription) {
        Content content = new Content(
                prescription.getPractitionerId(),
                prescription.getDisplay(),
                prescription.getDosage(),
                prescription.getQuantity(),
                prescription.getDaysSupply(),
                prescription.getRefills(),
                prescription.getIssuedAt(),
                zone.getId());
        outbox.add(
                QUEUE,
                "prescription",
                new RenderPrescription(
                        "prescription:" + prescription.getId(), "PRESCRIPTION", prescription.getPatientId(), content));
    }

    /**
     * As in healthpack-proto, {@code messages/pdf-render-prescription.json}, which document-service reads in its test
     * too.
     */
    private record RenderPrescription(String idempotencyKey, String type, UUID patientId, Content content) {}

    private record Content(
            UUID practitionerId,
            String drug,
            String dosage,
            int quantity,
            int daysSupply,
            int refills,
            Instant issuedAt,
            String timeZone) {}
}
