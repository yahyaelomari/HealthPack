package com.yahyaelomari.healthpack.billing.repository;

import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    boolean existsByEncounterId(UUID encounterId);

    /** The invoice, which nobody else can change before this transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Invoice> findAndHoldById(UUID id);

    Page<Invoice> findByStatusIn(Collection<InvoiceStatus> statuses, Pageable pageable);

    Page<Invoice> findByPatientIdAndStatusIn(UUID patientId, Collection<InvoiceStatus> statuses, Pageable pageable);

    /** Only those that were issued at some time: an invoice gets its number then. */
    Page<Invoice> findByPatientIdAndStatusInAndNumberIsNotNull(
            UUID patientId, Collection<InvoiceStatus> statuses, Pageable pageable);
}
