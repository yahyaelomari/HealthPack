package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.scheduling.api.dto.SetAvailabilityRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.WorkingHours;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.AvailabilityRule;
import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import com.yahyaelomari.healthpack.scheduling.exception.OverlappingHoursException;
import com.yahyaelomari.healthpack.scheduling.exception.PractitionerNotFoundException;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.AvailabilityRuleRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** When a practitioner works, and which of those slots are still free. */
@Service
@RequiredArgsConstructor
@Transactional
public class AvailabilityService {

    /** Nobody books further ahead than this, and a search doesn't look further either. */
    static final Period HORIZON = Period.ofYears(1);

    private final AvailabilityRuleRepository rules;
    private final AppointmentRepository appointments;
    private final PractitionerRepository practitioners;
    private final Clock clinicClock;

    public List<WorkingHours> replaceHours(UUID practitionerId, SetAvailabilityRequest request) {
        requirePractitioner(practitionerId);
        rules.deleteAllOf(practitionerId);
        try {
            rules.saveAllAndFlush(request.hours().stream()
                    .map(hours -> AvailabilityRule.builder()
                            .practitionerId(practitionerId)
                            .dayOfWeek(hours.day())
                            .startTime(hours.from())
                            .endTime(hours.to())
                            .slotMinutes(hours.slotMinutes())
                            .build())
                    .toList());
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("no_overlapping_hours")) {
                throw new OverlappingHoursException();
            }
            throw e;
        }
        return inOrder(request.hours().stream());
    }

    @Transactional(readOnly = true)
    public List<WorkingHours> findHours(UUID practitionerId) {
        requirePractitioner(practitionerId);
        return inOrder(rules.findByPractitionerId(practitionerId).stream()
                .map(rule -> new WorkingHours(
                        rule.getDayOfWeek(), rule.getStartTime(), rule.getEndTime(), rule.getSlotMinutes())));
    }

    /** The zone the clinic's hours are written in, and the one to show slots in. */
    public ZoneId timeZone() {
        return clinicClock.getZone();
    }

    /** Free slots from that date on, for that many days. Slots that have already started are left out. */
    @Transactional(readOnly = true)
    public List<Slot> findFreeSlots(UUID practitionerId, LocalDate from, int days) {
        requirePractitioner(practitionerId);
        LocalDate today = LocalDate.now(clinicClock);
        if (from.isAfter(today.plus(HORIZON))) {
            return List.of();
        }
        LocalDate end = from.plusDays(days); // the first day no longer included
        LocalDate first = from.isBefore(today) ? today : from;
        if (!first.isBefore(end)) {
            return List.of();
        }

        Instant now = clinicClock.instant();
        List<AvailabilityRule> hours = rules.findByPractitionerId(practitionerId);
        List<Appointment> booked = appointments.findBlocking(
                practitionerId,
                first.atStartOfDay(clinicClock.getZone()).toInstant(),
                end.atStartOfDay(clinicClock.getZone()).toInstant());
        return first.datesUntil(end)
                .flatMap(date -> hours.stream().flatMap(rule -> rule.slotsOn(date, clinicClock.getZone()).stream()))
                .filter(slot -> slot.start().isAfter(now))
                .filter(slot -> booked.stream().noneMatch(slot::overlaps))
                .sorted(Comparator.comparing(Slot::start))
                .toList();
    }

    /**
     * Whether this is exactly one of the practitioner's slots. It says nothing about the slot being
     * free: only {@code no_double_booking} can answer that without losing a race.
     */
    @Transactional(readOnly = true)
    public boolean isOffered(UUID practitionerId, Slot slot) {
        requirePractitioner(practitionerId);
        Instant horizon = LocalDate.now(clinicClock)
                .plus(HORIZON)
                .plusDays(1)
                .atStartOfDay(clinicClock.getZone())
                .toInstant();
        if (!slot.start().isAfter(clinicClock.instant()) || !slot.start().isBefore(horizon)) {
            return false;
        }
        LocalDate date = LocalDate.ofInstant(slot.start(), clinicClock.getZone());
        return rules.findByPractitionerId(practitionerId).stream()
                .anyMatch(rule -> rule.slotsOn(date, clinicClock.getZone()).contains(slot));
    }

    /** Whether an appointment already takes up part of this slot. */
    @Transactional(readOnly = true)
    public boolean isBooked(UUID practitionerId, Slot slot) {
        return !appointments
                .findBlocking(practitionerId, slot.start(), slot.end())
                .isEmpty();
    }

    private void requirePractitioner(UUID id) {
        if (!practitioners.existsById(id)) {
            throw new PractitionerNotFoundException(id);
        }
    }

    private static List<WorkingHours> inOrder(Stream<WorkingHours> hours) {
        return hours.sorted(Comparator.comparing(WorkingHours::day).thenComparing(WorkingHours::from))
                .toList();
    }
}
