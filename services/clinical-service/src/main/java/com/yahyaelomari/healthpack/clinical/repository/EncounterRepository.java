package com.yahyaelomari.healthpack.clinical.repository;

import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.domain.EncounterStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;

public interface EncounterRepository extends JpaRepository<Encounter, UUID> {

    Page<Encounter> findByPatientId(UUID patientId, Pageable pageable);

    /** The visit, which nobody can close before this transaction ends. For adding something to it. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Encounter> findAndHoldById(UUID id);

    List<Encounter> findByPatientIdAndStatus(UUID patientId, EncounterStatus status);
}
