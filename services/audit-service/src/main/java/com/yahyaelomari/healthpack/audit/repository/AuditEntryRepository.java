package com.yahyaelomari.healthpack.audit.repository;

import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AuditEntryRepository extends JpaRepository<AuditEntry, Long>, JpaSpecificationExecutor<AuditEntry> {

    boolean existsByEventId(UUID eventId);

    /** A part of the chain, both ends included. */
    List<AuditEntry> findByPositionBetweenOrderByPosition(long first, long last);

    /** The next entries about one patient. */
    List<AuditEntry> findByPatientIdAndPositionGreaterThanOrderByPosition(UUID patientId, long position, Limit limit);
}
