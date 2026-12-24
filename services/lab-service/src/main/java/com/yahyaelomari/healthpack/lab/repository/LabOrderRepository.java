package com.yahyaelomari.healthpack.lab.repository;

import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface LabOrderRepository extends JpaRepository<LabOrder, UUID> {

    Page<LabOrder> findByPatientIdAndStatusIn(UUID patientId, Collection<OrderStatus> statuses, Pageable pageable);

    /** The order, which nobody else can change before this transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LabOrder> findAndHoldById(UUID id);

    @Query("""
            SELECT o FROM LabOrder o
            WHERE o.status = OrderStatus.ORDERED
            ORDER BY CASE o.priority WHEN Priority.STAT THEN 0 WHEN Priority.URGENT THEN 1 ELSE 2 END, o.orderedAt, o.id""")
    Page<LabOrder> findWaiting(Pageable pageable);
}
