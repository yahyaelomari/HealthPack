package com.yahyaelomari.healthpack.lab.domain;

import jakarta.annotation.Nullable;
import java.math.BigDecimal;

/** Outside of these a patient is in danger, whatever the reference range says. */
public record CriticalLimit(
        String code,
        String unit,
        @Nullable BigDecimal below,
        @Nullable BigDecimal above) {}
