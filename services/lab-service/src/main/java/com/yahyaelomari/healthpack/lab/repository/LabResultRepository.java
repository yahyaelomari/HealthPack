package com.yahyaelomari.healthpack.lab.repository;

import com.yahyaelomari.healthpack.lab.domain.LabResult;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LabResultRepository extends JpaRepository<LabResult, UUID> {

    List<LabResult> findByLabOrderIdOrderByCode(UUID labOrderId);
}
