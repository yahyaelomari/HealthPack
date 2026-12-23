package com.yahyaelomari.healthpack.notification.domain;

public enum Priority {

    /** Waits for the end of the quiet hours. */
    ROUTINE,

    /** Goes out at any hour and can't be switched off, such as a dangerous lab value. */
    CRITICAL
}
