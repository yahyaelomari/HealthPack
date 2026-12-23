package com.yahyaelomari.healthpack.lab.api.dto;

import com.yahyaelomari.healthpack.lab.domain.Flag;
import jakarta.annotation.Nullable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * @param code LOINC
 * @param referenceLow the lowest normal value, if there is one
 * @param referenceHigh the highest normal value, if there is one
 * @param flag how far the value is from normal, if anybody can say
 */
public record LabResultResponse(
        UUID id,
        UUID labOrderId,
        String code,
        String display,
        BigDecimal value,
        String unit,
        @Nullable BigDecimal referenceLow,
        @Nullable BigDecimal referenceHigh,
        @Nullable Flag flag,
        Instant measuredAt) {}
