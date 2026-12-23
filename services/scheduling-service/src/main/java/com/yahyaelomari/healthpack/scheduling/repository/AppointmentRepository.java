package com.yahyaelomari.healthpack.scheduling.repository;

import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    List<Appointment> findByPatientId(UUID patientId);

    /** Appointments that take up time in this period: the same ones no_double_booking counts. */
    @Query("""
            select a from Appointment a
            where a.practitionerId = :practitionerId
              and a.status <> com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus.CANCELLED
              and a.slotStart < :to and a.slotEnd > :from""")
    List<Appointment> findBlocking(UUID practitionerId, Instant from, Instant to);

    List<Appointment> findByPractitionerIdAndSlotStartBetween(UUID practitionerId, Instant from, Instant to);
}
