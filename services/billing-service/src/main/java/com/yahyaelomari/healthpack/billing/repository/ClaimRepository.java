package com.yahyaelomari.healthpack.billing.repository;

import com.yahyaelomari.healthpack.billing.domain.Claim;
import com.yahyaelomari.healthpack.billing.domain.ClaimStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, UUID> {

    /** Only the ID: the claim itself is read once its invoice is held, so that it isn't an old copy. */
    @Query("SELECT c.invoiceId FROM Claim c WHERE c.id = :id")
    Optional<UUID> findInvoiceIdOf(UUID id);

    boolean existsByInvoiceIdAndStatus(UUID invoiceId, ClaimStatus status);

    Page<Claim> findByInvoiceId(UUID invoiceId, Pageable pageable);
}
