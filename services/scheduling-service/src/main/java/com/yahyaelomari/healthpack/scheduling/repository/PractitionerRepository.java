package com.yahyaelomari.healthpack.scheduling.repository;

import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;
import java.util.UUID;

public interface PractitionerRepository extends JpaRepository<Practitioner, UUID> {

    Optional<Practitioner> findByNpi(String npi);

    /** The practitioner, whom nobody else can change before this transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Practitioner> findAndHoldById(UUID id);

    Page<Practitioner> findBySpecialty(Specialty specialty, Pageable pageable);
}
