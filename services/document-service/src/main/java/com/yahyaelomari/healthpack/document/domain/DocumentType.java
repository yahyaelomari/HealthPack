package com.yahyaelomari.healthpack.document.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The documents this service can make. Who may open which is in DocumentAccess. */
@Getter
@RequiredArgsConstructor
public enum DocumentType {
    APPOINTMENT_CONFIRMATION("appointment-confirmation", AppointmentConfirmation.class),
    LAB_REPORT("lab-report", LabReport.class),
    PRESCRIPTION("prescription", Prescription.class),
    INVOICE("invoice", Invoice.class),

    /** The proof of a payment. */
    RECEIPT("receipt", Receipt.class);

    /** The template in {@code templates/pdf}, and the name of the file a patient downloads. */
    private final String template;

    private final Class<? extends DocumentContent> contentType;
}
