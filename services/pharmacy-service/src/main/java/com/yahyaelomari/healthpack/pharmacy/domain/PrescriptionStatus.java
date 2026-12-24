package com.yahyaelomari.healthpack.pharmacy.domain;

public enum PrescriptionStatus {
    /** Can be handed out, for the first time or as a refill. */
    ACTIVE,
    /** The last refill was handed out. The patient still takes it until the supply ends. */
    COMPLETED,
    /** The patient should stop taking it. */
    CANCELLED
}
