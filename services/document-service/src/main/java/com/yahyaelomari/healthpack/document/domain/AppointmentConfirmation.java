package com.yahyaelomari.healthpack.document.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * What an appointment confirmation says, apart from who the patient is.
 *
 * @param timeZone the clinic's, because the patient has to be there on time
 */
public record AppointmentConfirmation(String practitioner, Instant startsAt, Instant endsAt, ZoneId timeZone)
        implements DocumentContent {

    public AppointmentConfirmation {
        Objects.requireNonNull(practitioner, "practitioner is required");
        Objects.requireNonNull(startsAt, "startsAt is required");
        Objects.requireNonNull(endsAt, "endsAt is required");
        Objects.requireNonNull(timeZone, "timeZone is required");
    }

    public ZonedDateTime start() {
        return startsAt.atZone(timeZone);
    }

    public ZonedDateTime end() {
        return endsAt.atZone(timeZone);
    }
}
