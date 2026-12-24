package com.yahyaelomari.healthpack.clinical.api.dto;

import jakarta.annotation.Nullable;
import com.yahyaelomari.healthpack.clinical.domain.EncounterStatus;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;

import java.time.Instant;
import java.util.UUID;

public record EncounterResponse(

        UUID id,
        UUID patientId,
        UUID practitionerId,
        @Nullable UUID appointmentId,
        EncounterType type,
        EncounterStatus status,
        Instant startedAt,
        @Nullable Instant endedAt,
        @Nullable String reason,
        @Nullable String cancelReason,
        Instant createdAt,
        Instant updatedAt,
        long version
) {
}