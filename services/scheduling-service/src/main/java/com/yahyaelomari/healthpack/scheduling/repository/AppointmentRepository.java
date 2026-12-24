package com.yahyaelomari.healthpack.scheduling.repository;

import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.hibernate.LockOptions;
import org.hibernate.jpa.SpecHints;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    Page<Appointment> findByPatientId(UUID patientId, Pageable pageable);

    List<Appointment> findByPatientIdAndStatusInAndSlotStartAfter(
            UUID patientId, Collection<AppointmentStatus> statuses, Instant after);

    /** Appointments that take up time in this period: the same ones no_double_booking counts. */
    @Query("""
            select a from Appointment a
            where a.practitionerId = :practitionerId
              and a.status <> com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus.CANCELLED
              and a.slotStart < :to and a.slotEnd > :from""")
    List<Appointment> findBlocking(UUID practitionerId, Instant from, Instant to);

    /**
     * Appointments whose patient should be reminded now. They stay locked until the transaction ends, and
     * one that somebody is changing at this moment is left for the next time.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = SpecHints.HINT_SPEC_LOCK_TIMEOUT, value = "" + LockOptions.SKIP_LOCKED))
    @Query("select a from Appointment a where a.remindAt <= :now order by a.remindAt")
    List<Appointment> lockDueForReminder(Instant now, Limit limit);

    /** Leaves the version alone, or somebody who has the appointment open could no longer save their change. */
    @Modifying
    @Query("update Appointment a set a.remindAt = null where a in :reminded")
    void clearReminders(List<Appointment> reminded);

    /** Not as a query of our own: there, a caller's unknown sort field would end as a 500 instead of a 400. */
    Page<Appointment> findByPractitionerIdAndSlotStartGreaterThanEqualAndSlotStartLessThan(
            UUID practitionerId, Instant from, Instant to, Pageable pageable);

    boolean existsByPatientIdAndPractitionerIdAndStatusNot(
            UUID patientId, UUID practitionerId, AppointmentStatus status);

    /**
     * The next appointments of each patient, the soonest first. One query for all of them: for each patient the index
     * on (patient_id, slot_start) leads to the first one after now, and reading stops when the limit is reached.
     */
    @Query(nativeQuery = true, value = """
            SELECT upcoming.*
            FROM unnest(CAST(:patientIds AS uuid[])) AS asked (patient_id)
            CROSS JOIN LATERAL (
                SELECT * FROM appointment a
                WHERE a.patient_id = asked.patient_id
                  AND a.slot_start > :now
                  AND a.status IN ('REQUESTED', 'CONFIRMED')
                ORDER BY a.slot_start, a.id
                LIMIT :limit) AS upcoming
            ORDER BY upcoming.slot_start, upcoming.id""")
    List<Appointment> findUpcoming(UUID[] patientIds, Instant now, int limit);
}
