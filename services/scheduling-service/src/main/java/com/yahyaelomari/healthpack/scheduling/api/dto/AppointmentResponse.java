package com.yahyaelomari.healthpack.scheduling.api.dto;

import jakarta.annotation.Nullable;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;

import java.time.Instant;
import java.util.UUID;

public record AppointmentResponse(

        UUID id,
        UUID practitionerId,
        UUID patientId,
        Instant slotStart,
        Instant slotEnd,
        AppointmentStatus status,
        @Nullable String reason,
        @Nullable String cancelReason,
        Instant createdAt,
        Instant updatedAt,

        /** Echo this back in {@code If-Match} when rescheduling. */
        long version
) {

    /**
     * For an administrator, who plans when somebody comes and doesn't need to know why. What a patient or practitioner
     * wrote there is about the patient's health.
     */
    public AppointmentResponse withoutReasons() {
        return new AppointmentResponse(
                id, practitionerId, patientId, slotStart, slotEnd, status, null, null, createdAt, updatedAt, version);
    }
}
