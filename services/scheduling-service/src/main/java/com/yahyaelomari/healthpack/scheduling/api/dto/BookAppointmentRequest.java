package com.yahyaelomari.healthpack.scheduling.api.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Books one of the slots from {@code GET /practitioners/{id}/slots}. A time that
 * isn't one of them is refused; whether the slot is still free is decided by the
 * database's exclusion constraint.
 */
public record BookAppointmentRequest(

        @NotNull
        UUID practitionerId,

        @NotNull
        UUID patientId,

        @NotNull
        @Future(message = "an appointment cannot be booked in the past")
        Instant slotStart,

        @NotNull
        Instant slotEnd,

        @Size(max = 500)
        String reason
) {
}
