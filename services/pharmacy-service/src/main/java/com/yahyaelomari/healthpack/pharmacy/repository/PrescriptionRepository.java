package com.yahyaelomari.healthpack.pharmacy.repository;

import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PrescriptionRepository extends JpaRepository<Prescription, UUID> {

    Page<Prescription> findByPatientIdAndStatusIn(
            UUID patientId, Collection<PrescriptionStatus> statuses, Pageable pageable);

    /**
     * What a patient takes at the moment: everything that can be handed out, and what was handed out for the last time
     * and isn't used up yet. A cancelled prescription isn't among them, because the patient should stop.
     */
    @Query("""
            SELECT new com.yahyaelomari.healthpack.pharmacy.repository.TakenDrug(p.id, p.code, p.display, p.status)
            FROM Prescription p
            WHERE p.patientId = :patientId
              AND (p.status = PrescriptionStatus.ACTIVE
                   OR (p.status = PrescriptionStatus.COMPLETED AND p.supplyUntil > :now))""")
    Set<TakenDrug> findDrugsTakenBy(UUID patientId, Instant now);

    /** Until when the patient has some of a drug from prescriptions with nothing left to hand out. */
    @Query("""
            SELECT max(p.supplyUntil) FROM Prescription p
            WHERE p.patientId = :patientId AND p.code = :code AND p.status = PrescriptionStatus.COMPLETED""")
    Optional<Instant> findEndOfSupply(UUID patientId, String code);

    /** What each of these patients takes at the moment, the newest first. The same rule as for one patient above. */
    @Query("""
            SELECT p FROM Prescription p
            WHERE p.patientId IN :patientIds
              AND (p.status = PrescriptionStatus.ACTIVE
                   OR (p.status = PrescriptionStatus.COMPLETED AND p.supplyUntil > :now))
            ORDER BY p.issuedAt DESC, p.id DESC""")
    List<Prescription> findCurrent(Collection<UUID> patientIds, Instant now);
}
