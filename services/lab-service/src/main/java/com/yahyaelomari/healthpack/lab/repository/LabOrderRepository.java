package com.yahyaelomari.healthpack.lab.repository;

import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LabOrderRepository extends JpaRepository<LabOrder, UUID> {

    Page<LabOrder> findByPatientIdAndStatusIn(UUID patientId, Collection<OrderStatus> statuses, Pageable pageable);
}
