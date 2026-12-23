package com.yahyaelomari.healthpack.audit.repository;

import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEntryRepository extends JpaRepository<AuditEntry, Long> {

    boolean existsByEventId(UUID eventId);
}
