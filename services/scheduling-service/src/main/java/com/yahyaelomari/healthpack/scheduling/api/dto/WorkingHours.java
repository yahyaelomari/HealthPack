package com.yahyaelomari.healthpack.scheduling.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import java.time.LocalTime;

/** Hours on one day of every week, in the clinic's local time. */
public record WorkingHours(
        @NotNull DayOfWeek day,
        @NotNull @Schema(type = "string", example = "09:00") LocalTime from,
        @NotNull @Schema(type = "string", example = "12:00") LocalTime to,
        @Min(5) @Max(240) @Schema(example = "30") int slotMinutes) {

    @AssertTrue(message = "'to' must be after 'from'")
    @Schema(hidden = true)
    boolean isInOrder() {
        return from == null || to == null || to.isAfter(from); // a missing one has its own message
    }
}
