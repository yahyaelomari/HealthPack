package com.yahyaelomari.healthpack.notification.domain;

import java.util.Set;

/** The messages this service can write. A command that names another one ends in the dead-letter queue. */
public enum NotificationTemplate {
    APPOINTMENT_BOOKED,
    APPOINTMENT_MOVED,
    APPOINTMENT_CANCELLED,
    APPOINTMENT_REMINDER,

    /** For the practitioner who ordered the test. */
    LAB_RESULT_CRITICAL,

    /** For whoever wasn't there to read it. Not who wrote or what, because the message can show on a locked phone. */
    CHAT_MESSAGE,
    PAYMENT_RECEIVED;

    /** The name to show, such as "Dr. Jamie Doe". */
    public static final String PRACTITIONER = "practitioner";

    /** A moment, such as 2099-01-05T09:00:00Z. */
    public static final String STARTS_AT = "startsAt";

    /** Where the practice is, such as Europe/Paris, because that is the clock the patient goes by. */
    public static final String TIME_ZONE = "timeZone";

    /** The ID of the order, and nothing more: whose blood it is, which test and which value need a login. */
    public static final String LAB_ORDER = "labOrder";

    /** The number on it, such as 2026-000214. */
    public static final String INVOICE = "invoice";

    /** What the wording needs. */
    public Set<String> variables() {
        return switch (this) {
            case APPOINTMENT_BOOKED, APPOINTMENT_MOVED, APPOINTMENT_CANCELLED, APPOINTMENT_REMINDER ->
                Set.of(PRACTITIONER, STARTS_AT, TIME_ZONE);
            case LAB_RESULT_CRITICAL -> Set.of(LAB_ORDER);
            case CHAT_MESSAGE -> Set.of();
            case PAYMENT_RECEIVED -> Set.of(INVOICE);
        };
    }

    /** Where in the web app the message leads. */
    public String page() {
        return switch (this) {
            case APPOINTMENT_BOOKED, APPOINTMENT_MOVED, APPOINTMENT_CANCELLED, APPOINTMENT_REMINDER -> "/appointments";
            case LAB_RESULT_CRITICAL -> "/";
            case CHAT_MESSAGE -> "/chat";
            case PAYMENT_RECEIVED -> "/invoices";
        };
    }
}
