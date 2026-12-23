package com.yahyaelomari.healthpack.document.domain;

public enum JobStatus {

    /** Asked for, or tried without success and waiting for the next try. */
    PENDING,

    /** The document is stored. */
    COMPLETE,

    /** Tried often enough. Somebody has to look at it. */
    FAILED
}
