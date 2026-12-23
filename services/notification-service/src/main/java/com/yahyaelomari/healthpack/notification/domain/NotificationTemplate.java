package com.yahyaelomari.healthpack.notification.domain;

/** The messages this service can write. A command that names another one ends in the dead-letter queue. */
public enum NotificationTemplate {
    APPOINTMENT_BOOKED,
    APPOINTMENT_CANCELLED,
    APPOINTMENT_REMINDER
}
