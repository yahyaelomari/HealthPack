package com.yahyaelomari.healthpack.billing.domain;

public enum ClaimStatus {
    /** The insurer hasn't answered yet. */
    OPEN,
    /** The insurer pays the invoice, or a part of it. */
    ACCEPTED,
    DENIED
}
