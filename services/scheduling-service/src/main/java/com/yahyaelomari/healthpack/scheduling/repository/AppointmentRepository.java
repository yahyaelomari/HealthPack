package com.yahyaelomari.healthpack.scheduling.repository;

import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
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
import java.util.List;
import java.util.UUID;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    Page<Appointment> findByPatientId(UUID patientId, Pageable pageable);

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
}
