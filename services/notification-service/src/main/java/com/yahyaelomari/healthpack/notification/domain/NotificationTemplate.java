package com.yahyaelomari.healthpack.notification.domain;

import java.util.Set;

/** The messages this service can write. A command that names another one ends in the dead-letter queue. */
public enum NotificationTemplate {
    APPOINTMENT_BOOKED,
    APPOINTMENT_MOVED,
    APPOINTMENT_CANCELLED,
    APPOINTMENT_REMINDER;

    /** The name to show, such as "Dr. Jamie Doe". */
    public static final String PRACTITIONER = "practitioner";

    /** A moment, such as 2099-01-05T09:00:00Z. */
    public static final String STARTS_AT = "startsAt";

    /** Where the practice is, such as Europe/Paris, because that is the clock the patient goes by. */
    public static final String TIME_ZONE = "timeZone";

    /** What the wording needs. Every message is about an appointment, so they are the same for all. */
    public Set<String> variables() {
        return Set.of(PRACTITIONER, STARTS_AT, TIME_ZONE);
    }
}
