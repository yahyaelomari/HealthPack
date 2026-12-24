package com.yahyaelomari.healthpack.lab.domain;

/** How long the laboratory may take. */
public enum Priority {
    ROUTINE,
    URGENT,
    /** Before everything else: someone waits for the result to decide. */
    STAT
}
