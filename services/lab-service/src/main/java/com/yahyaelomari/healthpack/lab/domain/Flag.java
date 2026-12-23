package com.yahyaelomari.healthpack.lab.domain;

import jakarta.annotation.Nullable;
import java.math.BigDecimal;

/** How far a value is from normal. */
public enum Flag {
    NORMAL,
    LOW,
    HIGH,
    /** So low that the patient is in danger now. */
    CRITICAL_LOW,
    /** So high that the patient is in danger now. */
    CRITICAL_HIGH;

    public boolean isCritical() {
        return this == CRITICAL_LOW || this == CRITICAL_HIGH;
    }

    /** What the limits say about a value. A limit itself is still inside. Null when there is no limit to compare with. */
    @Nullable
    static Flag of(BigDecimal value, @Nullable BigDecimal low, @Nullable BigDecimal high, Flag below, Flag above) {
        if (low != null && value.compareTo(low) < 0) {
            return below;
        }
        if (high != null && value.compareTo(high) > 0) {
            return above;
        }
        return low == null && high == null ? null : NORMAL;
    }

    /** The one that needs more attention. Null counts as "nobody can say", so anything wins against it. */
    @Nullable
    static Flag worse(@Nullable Flag one, @Nullable Flag other) {
        if (one == null || other == null) {
            return one == null ? other : one;
        }
        return other.urgency() > one.urgency() ? other : one;
    }

    private int urgency() {
        return switch (this) {
            case NORMAL -> 0;
            case LOW, HIGH -> 1;
            case CRITICAL_LOW, CRITICAL_HIGH -> 2;
        };
    }
}
