package com.yahyaelomari.healthpack.lab.repository;

import com.yahyaelomari.healthpack.lab.domain.LabResult;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LabResultRepository extends JpaRepository<LabResult, UUID> {

    Page<LabResult> findByPatientId(UUID patientId, Pageable pageable);

    Page<LabResult> findByPatientIdAndCode(UUID patientId, String code, Pageable pageable);

    List<LabResult> findByLabOrderIdOrderByCode(UUID labOrderId);

    /**
     * The newest value of each test of each patient. DISTINCT ON keeps the first row of each pair, and the index on
     * (patient_id, code, measured_at DESC) already has them in this order. Of two values with the same time the one
     * that arrived last counts.
     */
    @Query(nativeQuery = true, value = """
            SELECT DISTINCT ON (patient_id, code) *
            FROM lab_result
            WHERE patient_id IN (:patientIds)
            ORDER BY patient_id, code, measured_at DESC, created_at DESC, id""")
    List<LabResult> findLatest(Collection<UUID> patientIds);
}
