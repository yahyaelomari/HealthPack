package com.yahyaelomari.healthpack.bff.api.dto;

import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/** @param supplyUntil null as long as nothing was handed out */
public record Prescription(
        UUID id,
        UUID practitionerId,
        String code,
        String display,
        String dosage,
        int refillsLeft,
        Instant issuedAt,
        @Nullable Instant supplyUntil) {}
