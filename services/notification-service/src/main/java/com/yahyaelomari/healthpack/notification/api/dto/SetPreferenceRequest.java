package com.yahyaelomari.healthpack.notification.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import java.time.ZoneId;

public record SetPreferenceRequest(
        @NotNull Boolean emailEnabled,
        @NotNull Boolean smsEnabled,
        @Schema(type = "string", example = "22:00") LocalTime quietStart,
        @Schema(type = "string", example = "07:00") LocalTime quietEnd,
        @NotNull @Schema(example = "Europe/Paris") String timeZone) {

    @AssertTrue(message = "'quietStart' and 'quietEnd' go together")
    @Schema(hidden = true)
    boolean isQuietHoursComplete() {
        return (quietStart == null) == (quietEnd == null);
    }

    @AssertTrue(message = "'timeZone' is not a known time zone, such as Europe/Paris")
    @Schema(hidden = true)
    boolean isTimeZoneKnown() {
        return timeZone == null || ZoneId.getAvailableZoneIds().contains(timeZone);
    }
}
