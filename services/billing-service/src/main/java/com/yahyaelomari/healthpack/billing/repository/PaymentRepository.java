package com.yahyaelomari.healthpack.billing.repository;

import com.yahyaelomari.healthpack.billing.domain.Payment;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    /** Only the ID: the payment itself is read once its invoice is held, so that it isn't an old copy. */
    @Query("SELECT p.invoiceId FROM Payment p WHERE p.id = :id")
    Optional<UUID> findInvoiceIdOf(UUID id);

    Optional<Payment> findByInvoiceIdAndStatusIn(UUID invoiceId, Collection<PaymentStatus> statuses);

    boolean existsByInvoiceIdAndStatusIn(UUID invoiceId, Collection<PaymentStatus> statuses);

    Page<Payment> findByInvoiceId(UUID invoiceId, Pageable pageable);

    Page<Payment> findByStatusIn(Collection<PaymentStatus> statuses, Pageable pageable);

    long countByStatus(PaymentStatus status);

    /** The ones that somebody has to look at by now, the longest waiting first. */
    @Query("SELECT p.id FROM Payment p WHERE p.nextCheckAt <= :now ORDER BY p.nextCheckAt")
    List<UUID> findDue(Instant now, Limit limit);
}
