package com.yahyaelomari.healthpack.scheduling.api.dto;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

/** One of the slots from {@code GET /practitioners/{id}/slots}. */
public record HoldSlotRequest(
        @NotNull UUID practitionerId,
        @NotNull Instant slotStart,
        @NotNull Instant slotEnd) {}
