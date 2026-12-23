package com.yahyaelomari.healthpack.notification.domain;

public enum Channel {
    EMAIL,

    /** A message in the patient's browser. */
    PUSH,

    /** A text message, for whoever asked for it. */
    SMS
}
