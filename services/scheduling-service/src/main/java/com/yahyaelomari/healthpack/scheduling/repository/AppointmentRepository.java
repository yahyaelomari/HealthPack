package com.yahyaelomari.healthpack.scheduling.repository;

import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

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

    @Query("""
            select a from Appointment a
            where a.practitionerId = :practitionerId and a.slotStart >= :from and a.slotStart < :to""")
    Page<Appointment> findStartingIn(UUID practitionerId, Instant from, Instant to, Pageable pageable);
}
