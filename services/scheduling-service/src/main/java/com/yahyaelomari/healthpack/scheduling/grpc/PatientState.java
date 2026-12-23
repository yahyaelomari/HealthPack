package com.yahyaelomari.healthpack.scheduling.grpc;

/** What patient-service says about an ID. */
public enum PatientState {

    /** There is no such patient. */
    MISSING,

    /** They left, died, or the record was a duplicate. Nothing new may be recorded for them. */
    CLOSED,

    ACTIVE
}
