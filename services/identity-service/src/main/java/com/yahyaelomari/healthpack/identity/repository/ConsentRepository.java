package com.yahyaelomari.healthpack.identity.repository;

import com.yahyaelomari.healthpack.identity.domain.Consent;
import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Not a JpaRepository, because that can delete, and a consent never disappears. */
public interface ConsentRepository extends Repository<Consent, UUID> {

    /**
     * Allows it, unless it is allowed already. When the same patient does it twice at once, the second one waits here
     * until the first is saved.
     *
     * @return 1, or 0 when it was allowed before
     */
    @Modifying
    @Query(nativeQuery = true, value = """
                    INSERT INTO consent (id, patient_id, scope, granted_at, version)
                    VALUES (:id, :patientId, :scope, :now, 0)
                    ON CONFLICT (patient_id, scope) WHERE withdrawn_at IS NULL DO NOTHING""")
    int allow(UUID id, UUID patientId, String scope, Instant now);

    boolean existsByPatientIdAndScopeAndWithdrawnAtIsNull(UUID patientId, ConsentScope scope);

    /** The open one, which nobody else can change before this transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Consent> findAndHoldByPatientIdAndScopeAndWithdrawnAtIsNull(UUID patientId, ConsentScope scope);

    /** The one that counts now: the open one, or else the one that was withdrawn last. */
    @Query("""
            SELECT c FROM Consent c
            WHERE c.patientId = :patientId AND c.scope = :scope
            ORDER BY c.withdrawnAt DESC NULLS FIRST LIMIT 1""")
    Optional<Consent> findLatest(UUID patientId, ConsentScope scope);

    Page<Consent> findByPatientId(UUID patientId, Pageable pageable);
}
