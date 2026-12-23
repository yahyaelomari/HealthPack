package com.yahyaelomari.healthpack.notification.repository;

import com.yahyaelomari.healthpack.notification.domain.DeliveryAttempt;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, UUID> {

    List<DeliveryAttempt> findByRequestIdOrderByAttemptedAt(UUID requestId);
}
