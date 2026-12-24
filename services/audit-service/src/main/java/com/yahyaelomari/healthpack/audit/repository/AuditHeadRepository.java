package com.yahyaelomari.healthpack.audit.repository;

import com.yahyaelomari.healthpack.audit.domain.AuditHead;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface AuditHeadRepository extends Repository<AuditHead, Short> {

    /** Waits until nobody else is adding an entry, and keeps the others out until this transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT head FROM AuditHead head")
    AuditHead lock();

    @Query("SELECT head FROM AuditHead head")
    AuditHead read();
}
