package com.yahyaelomari.healthpack.pharmacy.repository;

import com.yahyaelomari.healthpack.pharmacy.domain.Dispense;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DispenseRepository extends JpaRepository<Dispense, UUID> {

    Optional<Dispense> findByPrescriptionIdAndIdempotencyKey(UUID prescriptionId, UUID idempotencyKey);

    /** At most 13: the first time and 12 refills. */
    List<Dispense> findByPrescriptionIdOrderByNumber(UUID prescriptionId);
}
