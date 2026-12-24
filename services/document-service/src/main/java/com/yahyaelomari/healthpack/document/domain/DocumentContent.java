package com.yahyaelomari.healthpack.document.domain;

import jakarta.annotation.Nullable;
import java.util.UUID;

/** The part of a document that its sender knows. One record per {@link DocumentType}. */
public sealed interface DocumentContent permits AppointmentConfirmation, LabReport, Prescription, Invoice, Receipt {

    /** Who ordered or prescribed what is in it. Their name is looked up when the document is made. */
    @Nullable
    default UUID practitionerId() {
        return null;
    }

    /** Their name, if the sender put it in already. */
    @Nullable
    default String practitioner() {
        return null;
    }
}
