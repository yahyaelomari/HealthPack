package com.yahyaelomari.healthpack.notification.repository;

import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRequestRepository extends JpaRepository<NotificationRequest, UUID> {

    boolean existsByDedupeKey(String dedupeKey);

    Page<NotificationRequest> findByStatus(NotificationStatus status, Pageable pageable);
}
