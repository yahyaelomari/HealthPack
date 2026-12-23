package com.yahyaelomari.healthpack.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Paris is one hour ahead of UTC in January. */
class NotificationPreferenceTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    @ParameterizedTest(name = "quiet {0} to {1}: ready at {2}, sent at {3}")
    @CsvSource({
        // overnight, 22:00 to 7:00 in Paris
        "22:00, 07:00, 2099-01-05T20:59:59Z, 2099-01-05T20:59:59Z",
        "22:00, 07:00, 2099-01-05T21:00:00Z, 2099-01-06T06:00:00Z",
        "22:00, 07:00, 2099-01-05T23:30:00Z, 2099-01-06T06:00:00Z",
        "22:00, 07:00, 2099-01-06T05:59:59Z, 2099-01-06T06:00:00Z",
        "22:00, 07:00, 2099-01-06T06:00:00Z, 2099-01-06T06:00:00Z",
        // within one day, 13:00 to 15:00 in Paris
        "13:00, 15:00, 2099-01-05T11:59:00Z, 2099-01-05T11:59:00Z",
        "13:00, 15:00, 2099-01-05T12:30:00Z, 2099-01-05T14:00:00Z",
        "13:00, 15:00, 2099-01-05T14:00:00Z, 2099-01-05T14:00:00Z",
        // a start that equals the end means no quiet hours, and so does having none
        "08:00, 08:00, 2099-01-05T07:00:00Z, 2099-01-05T07:00:00Z",
        ",      ,      2099-01-05T02:00:00Z, 2099-01-05T02:00:00Z",
    })
    void aMessageWaitsForTheEndOfTheQuietHours(LocalTime start, LocalTime end, Instant ready, Instant sent) {
        assertThat(preference(start, end).earliestSend(ready)).isEqualTo(sent);
    }

    @Test
    void theEndIsRightInTheNightTheClocksChange() {
        // On 30 March 2025 Paris jumped from 2:00 to 3:00, so 7:00 was 5:00 UTC and not 6:00
        NotificationPreference preference = preference(LocalTime.of(22, 0), LocalTime.of(7, 0));

        assertThat(preference.earliestSend(Instant.parse("2025-03-29T22:00:00Z")))
                .isEqualTo(Instant.parse("2025-03-30T05:00:00Z"));
    }

    @Test
    void quietHoursNeedAStartAndAnEnd() {
        LocalTime ten = LocalTime.of(22, 0);

        assertThatThrownBy(() -> preference(ten, null)).isInstanceOf(IllegalArgumentException.class);
    }

    private static NotificationPreference preference(LocalTime start, LocalTime end) {
        return new NotificationPreference(UUID.randomUUID(), true, false, start, end, PARIS);
    }
}
