package com.yahyaelomari.healthpack.notification.api.dto;

import jakarta.annotation.Nullable;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalTime;

/** Quiet hours are null for someone who has none. */
public record PreferenceResponse(
        boolean emailEnabled,
        boolean smsEnabled,
        @Schema(type = "string", example = "22:00") @Nullable LocalTime quietStart,
        @Schema(type = "string", example = "07:00") @Nullable LocalTime quietEnd,
        String timeZone) {

    public static PreferenceResponse of(NotificationPreference preference) {
        return new PreferenceResponse(
                preference.isEmailEnabled(),
                preference.isSmsEnabled(),
                preference.getQuietStart(),
                preference.getQuietEnd(),
                preference.getTimeZone().getId());
    }
}
