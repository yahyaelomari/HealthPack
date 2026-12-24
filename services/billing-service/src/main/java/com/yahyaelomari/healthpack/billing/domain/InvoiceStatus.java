package com.yahyaelomari.healthpack.billing.domain;

public enum InvoiceStatus {
    /** An administrator still works on it. The only one in which its lines can change. */
    DRAFT,
    /** The patient has it, and has to pay. */
    ISSUED,
    PAID,
    /** Nobody has to pay it, and it stays in the books. */
    VOID
}
