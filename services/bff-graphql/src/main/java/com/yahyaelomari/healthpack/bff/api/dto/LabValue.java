package com.yahyaelomari.healthpack.bff.api.dto;

import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * @param flag text and not an enum. If lab-service gets a new one, this one field fails and says so, while a flag that
 *     is quietly left out would make a dangerous value look harmless
 */
public record LabValue(
        UUID labOrderId,
        String code,
        String display,
        String value,
        String unit,
        @Nullable String referenceLow,
        @Nullable String referenceHigh,
        @Nullable String flag,
        Instant measuredAt) {}
