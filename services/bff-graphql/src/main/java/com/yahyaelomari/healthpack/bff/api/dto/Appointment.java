package com.yahyaelomari.healthpack.bff.api.dto;

import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * @param reason null when the patient gave none, or when it is hidden
 * @param reasonHidden the caller may see the appointment, but not why the patient comes
 */
public record Appointment(
        UUID id,
        UUID practitionerId,
        Instant startsAt,
        Instant endsAt,
        @Nullable String reason,
        boolean reasonHidden) {

    public Appointment withoutReason() {
        return new Appointment(id, practitionerId, startsAt, endsAt, null, true);
    }
}
