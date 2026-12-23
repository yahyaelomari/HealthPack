package com.yahyaelomari.healthpack.lab.repository;

import com.yahyaelomari.healthpack.lab.domain.LabResult;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LabResultRepository extends JpaRepository<LabResult, UUID> {

    Page<LabResult> findByPatientId(UUID patientId, Pageable pageable);

    Page<LabResult> findByPatientIdAndCode(UUID patientId, String code, Pageable pageable);

    List<LabResult> findByLabOrderIdOrderByCode(UUID labOrderId);
}
