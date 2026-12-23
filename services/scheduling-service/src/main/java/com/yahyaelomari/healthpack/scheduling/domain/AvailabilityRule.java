package com.yahyaelomari.healthpack.scheduling.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Hours a practitioner works on one day of every week, cut into slots of equal length. Two rules of
 * one practitioner can't overlap: {@code no_overlapping_hours} in {@code V2__availability.sql}.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "availability_rule")
public class AvailabilityRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "practitioner_id", nullable = false, updatable = false)
    private UUID practitionerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, length = 9)
    private DayOfWeek dayOfWeek;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "slot_minutes", nullable = false)
    private int slotMinutes;

    @Builder
    public AvailabilityRule(
            UUID practitionerId, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime, int slotMinutes) {
        this.practitionerId = Objects.requireNonNull(practitionerId, "practitionerId is required");
        this.dayOfWeek = Objects.requireNonNull(dayOfWeek, "dayOfWeek is required");
        this.startTime = Objects.requireNonNull(startTime, "startTime is required");
        this.endTime = Objects.requireNonNull(endTime, "endTime is required");
        if (!endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("endTime must be after startTime");
        }
        if (slotMinutes <= 0) {
            throw new IllegalArgumentException("slotMinutes must be positive");
        }
        this.slotMinutes = slotMinutes;
    }

    /** The slots this rule gives on that date; none when it is about another day of the week. */
    public List<Slot> slotsOn(LocalDate date, ZoneId zone) {
        if (date.getDayOfWeek() != dayOfWeek) {
            return List.of();
        }
        Duration length = Duration.ofMinutes(slotMinutes);
        LocalDateTime close = date.atTime(endTime);
        List<Slot> slots = new ArrayList<>();
        for (LocalDateTime start = date.atTime(startTime);
                !start.plus(length).isAfter(close);
                start = start.plus(length)) {
            // When the clocks go forward, an hour of local times doesn't exist: nobody can come at 2:30.
            if (!zone.getRules().getValidOffsets(start).isEmpty()) {
                Instant from = start.atZone(zone).toInstant();
                slots.add(new Slot(from, from.plus(length)));
            }
        }
        return slots;
    }
}
