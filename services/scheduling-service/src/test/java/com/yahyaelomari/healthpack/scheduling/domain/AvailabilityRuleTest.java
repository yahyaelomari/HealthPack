package com.yahyaelomari.healthpack.scheduling.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AvailabilityRuleTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final LocalDate MONDAY = LocalDate.of(2099, 1, 5);

    @Test
    void theHoursAreCutIntoSlotsAndALeftoverIsNotOffered() {
        AvailabilityRule rule = rule(DayOfWeek.MONDAY, "09:00", "10:20", 30);

        assertThat(rule.slotsOn(MONDAY, PARIS))
                .containsExactly(
                        new Slot(Instant.parse("2099-01-05T08:00:00Z"), Instant.parse("2099-01-05T08:30:00Z")),
                        new Slot(Instant.parse("2099-01-05T08:30:00Z"), Instant.parse("2099-01-05T09:00:00Z")));
    }

    @Test
    void anotherDayOfTheWeekHasNoSlots() {
        assertThat(rule(DayOfWeek.TUESDAY, "09:00", "12:00", 30).slotsOn(MONDAY, PARIS))
                .isEmpty();
    }

    @Test
    void nineOClockStaysNineOClockWhenTheClocksChange() {
        AvailabilityRule rule = rule(DayOfWeek.MONDAY, "09:00", "09:30", 30);

        assertThat(rule.slotsOn(LocalDate.of(2026, 3, 23), PARIS).getFirst().start())
                .isEqualTo(Instant.parse("2026-03-23T08:00:00Z"));
        assertThat(rule.slotsOn(LocalDate.of(2026, 3, 30), PARIS).getFirst().start())
                .isEqualTo(Instant.parse("2026-03-30T07:00:00Z"));
    }

    @Test
    void theHourThatDoesNotExistIsNotOffered() {
        // On 29 March 2026 the clocks in Paris go from 2:00 straight to 3:00
        AvailabilityRule rule = rule(DayOfWeek.SUNDAY, "01:00", "04:00", 60);

        assertThat(rule.slotsOn(LocalDate.of(2026, 3, 29), PARIS))
                .extracting(Slot::start)
                .containsExactly(Instant.parse("2026-03-29T00:00:00Z"), Instant.parse("2026-03-29T01:00:00Z"));
    }

    @Test
    void hoursUntilJustBeforeMidnightDoNotRunIntoTheNextDay() {
        assertThat(rule(DayOfWeek.MONDAY, "22:00", "23:59", 60).slotsOn(MONDAY, PARIS))
                .hasSize(1);
    }

    private static AvailabilityRule rule(DayOfWeek day, String from, String to, int minutes) {
        return new AvailabilityRule(UUID.randomUUID(), day, LocalTime.parse(from), LocalTime.parse(to), minutes);
    }
}
