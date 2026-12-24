package com.yahyaelomari.healthpack.document.domain;

import jakarta.annotation.Nullable;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * What a laboratory measured for one order.
 *
 * @param practitionerId who ordered it
 * @param test the name of what was ordered
 * @param timeZone the clinic's, to show the times in
 */
public record LabReport(UUID practitionerId, String test, Instant reportedAt, ZoneId timeZone, List<Value> values)
        implements DocumentContent {

    public LabReport {
        Objects.requireNonNull(practitionerId, "practitionerId is required");
        Objects.requireNonNull(test, "test is required");
        Objects.requireNonNull(reportedAt, "reportedAt is required");
        Objects.requireNonNull(timeZone, "timeZone is required");
        values = List.copyOf(Objects.requireNonNull(values, "values are required"));
        if (values.isEmpty()) {
            throw new IllegalArgumentException("a lab report needs at least one value");
        }
    }

    public ZonedDateTime reported() {
        return reportedAt.atZone(timeZone);
    }

    /**
     * @param value as a text, because 4.10 was measured more exactly than 4.1
     * @param normal the normal range in words, such as "3.5 to 5.1"
     * @param flag null when nobody can say, which isn't the same as normal
     */
    public record Value(
            String name,
            String value,
            String unit,
            @Nullable String normal,
            @Nullable Flag flag,
            @Nullable Instant measuredAt) {

        public Value {
            Objects.requireNonNull(name, "name is required");
            Objects.requireNonNull(value, "value is required");
            Objects.requireNonNull(unit, "unit is required");
        }

        public String inWords() {
            return flag == null ? "No normal range given" : flag.getWords();
        }

        public boolean isOutside() {
            return flag != null && flag != Flag.NORMAL;
        }
    }

    /** How far a value is from normal, in the same words as the web app. A word also helps who can't see a colour. */
    @Getter
    @RequiredArgsConstructor
    public enum Flag {
        NORMAL("Normal"),
        LOW("Below normal"),
        HIGH("Above normal"),
        CRITICAL_LOW("Far below normal"),
        CRITICAL_HIGH("Far above normal");

        private final String words;
    }
}
