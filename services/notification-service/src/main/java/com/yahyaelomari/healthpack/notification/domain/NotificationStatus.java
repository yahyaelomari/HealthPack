package com.yahyaelomari.healthpack.notification.domain;

/** Everything but {@link #PENDING} is final. */
public enum NotificationStatus {

    /** Waiting for its first attempt, the next one, or the end of the quiet hours. */
    PENDING,

    /** Handed to the mail server. */
    SENT,

    /** Given up: every attempt failed, or there is no address. */
    FAILED,

    /** Too late to be useful, such as a reminder for an appointment that has begun. */
    EXPIRED,

    /** The recipient doesn't want this kind of message. */
    SUPPRESSED
}
