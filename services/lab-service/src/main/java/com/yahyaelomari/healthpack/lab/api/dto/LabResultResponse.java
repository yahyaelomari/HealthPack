package com.yahyaelomari.healthpack.lab.api.dto;

import jakarta.annotation.Nullable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * @param code LOINC
 * @param referenceLow the lowest normal value, if there is one
 * @param referenceHigh the highest normal value, if there is one
 */
public record LabResultResponse(
        UUID id,
        String code,
        String display,
        BigDecimal value,
        String unit,
        @Nullable BigDecimal referenceLow,
        @Nullable BigDecimal referenceHigh,
        Instant measuredAt) {}
