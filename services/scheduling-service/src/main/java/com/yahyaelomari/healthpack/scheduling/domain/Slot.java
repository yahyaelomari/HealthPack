package com.yahyaelomari.healthpack.scheduling.domain;

import java.time.Instant;

/** A stretch of time that can be booked as one appointment. */
public record Slot(Instant start, Instant end) {

    public boolean overlaps(Appointment appointment) {
        return start.isBefore(appointment.getSlotEnd())
                && appointment.getSlotStart().isBefore(end);
    }
}
