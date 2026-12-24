package com.yahyaelomari.healthpack.bff.api.dto;

import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/** One thing that happened. The schema says which fields belong to which kind. */
public record TimelineEntry(
        UUID id,
        TimelineKind kind,
        UUID encounterId,
        UUID practitionerId,
        Instant happenedAt,
        @Nullable String visitType,
        @Nullable String status,
        @Nullable String code,
        @Nullable String text,
        @Nullable String value,
        @Nullable String unit) {}
